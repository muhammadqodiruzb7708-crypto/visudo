package dev.visudo.test;

import dev.visudo.client.modules.AutoBreedModule;
import dev.visudo.client.modules.AutoFarmModule;
import dev.visudo.client.modules.AutoFishModule;
import dev.visudo.client.modules.LightOverlayModule;
import dev.visudo.client.modules.ToolSaverModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.SpawnRisk;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;

/** light-overlay, auto-farm, auto-breed, tool-saver and auto-fish in a world of their own, apart from the other groups. */
@SuppressWarnings("UnstableApiUsage")
public final class VisudoLifeGameTest implements FabricClientGameTest {
    private static final int X = 3000, Y = 120, Z = 3000;

    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(client -> {
            client.options.framerateLimit().set(30);
            client.options.renderDistance().set(5);
        });
        context.waitTicks(5);
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getClientWorld().waitForChunksRender();
            var srv = singleplayer.getServer();
            run(context, s -> srv.runCommand(s));
        }
    }

    private static Module on(String name) {
        Module m = Modules.get(name);
        if (m == null) throw new AssertionError("module is not registered: " + name);
        if (!Modules.setEnabled(m, true)) throw new AssertionError("module did not turn on: " + name);
        return m;
    }

    private static void off(String name) {
        Module m = Modules.get(name);
        if (!m.isEnabled()) throw new AssertionError("module turned itself off (it kept failing): " + name);
        Modules.setEnabled(m, false);
    }

    private static void run(ClientGameTestContext context, Consumer<String> server) {
        server.accept("gamemode survival @a");
        server.accept("time set noon");
        server.accept("weather clear");
        server.accept("forceload add " + (X - 16) + " " + (Z - 16) + " " + (X + 16) + " " + (Z + 16));
        server.accept("fill " + (X - 8) + " " + (Y - 1) + " " + (Z - 8) + " " + (X + 8) + " " + (Y - 1) + " " + (Z + 8) + " minecraft:stone");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 35");
        server.accept("clear @a");
        context.waitTicks(100);

        // light-overlay: the open platform is dangerous at night only, a torch makes its surroundings safe
        context.runOnClient(client -> on("light-overlay"));
        context.waitTicks(30);
        context.runOnClient(client -> {
            var spots = ((LightOverlayModule) Modules.get("light-overlay")).spots();
            System.out.println("VISUDO-LIFE light spots=" + spots.size());
            if (spots.size() < 40 || spots.stream().anyMatch(s -> s.risk() != SpawnRisk.NIGHT)) throw new AssertionError("open ground should give yellow spots: " + spots.size());
        });
        context.takeScreenshot("23-light-overlay");
        server.accept("setblock " + X + " " + Y + " " + (Z + 3) + " minecraft:torch");
        context.waitTicks(30);
        context.runOnClient(client -> {
            var spots = ((LightOverlayModule) Modules.get("light-overlay")).spots();
            if (spots.stream().anyMatch(s -> s.pos().distManhattan(new BlockPos(X, Y, Z + 3)) < 10)) throw new AssertionError("spots next to a torch are still marked");
        });
        context.takeScreenshot("24-light-torch");
        context.runOnClient(client -> off("light-overlay"));
        server.accept("setblock " + X + " " + Y + " " + (Z + 3) + " minecraft:air");

        // auto-farm: three ripe wheat plants are harvested and sown again
        for (int i = -1; i <= 1; i++) {
            server.accept("setblock " + (X + i) + " " + (Y - 1) + " " + (Z + 2) + " minecraft:farmland[moisture=7]");
            server.accept("setblock " + (X + i) + " " + Y + " " + (Z + 2) + " minecraft:wheat[age=7]");
        }
        server.accept("item replace entity @a hotbar.1 with minecraft:wheat_seeds 8");
        context.waitTicks(20);
        context.runOnClient(client -> on("auto-farm"));
        context.waitTicks(80);
        context.runOnClient(client -> {
            AutoFarmModule farm = (AutoFarmModule) Modules.get("auto-farm");
            System.out.println("VISUDO-LIFE farm harvested=" + farm.harvested() + " sown=" + farm.sown());
            for (int i = -1; i <= 1; i++) {
                var s = client.level.getBlockState(new BlockPos(X + i, Y, Z + 2));
                if (!s.is(Blocks.WHEAT) || ((CropBlock) s.getBlock()).getAge(s) >= 7) throw new AssertionError("wheat was not harvested and sown again: " + s);
            }
            off("auto-farm");
        });

        // auto-breed: two grown cows get one wheat each, and are not fed again
        server.accept("clear @a");
        server.accept("item replace entity @a hotbar.2 with minecraft:wheat 10");
        server.accept("summon minecraft:cow " + (X - 1.5) + " " + Y + " " + (Z + 1.0) + " {NoAI:1b}");
        server.accept("summon minecraft:cow " + (X + 2.0) + " " + Y + " " + (Z + 1.0) + " {NoAI:1b}");
        context.waitTicks(20);
        context.runOnClient(client -> on("auto-breed"));
        context.waitTicks(60);
        context.runOnClient(client -> {
            int left = client.player.getInventory().getItem(2).getCount();
            System.out.println("VISUDO-LIFE breed fed=" + ((AutoBreedModule) Modules.get("auto-breed")).fed() + " wheat left=" + left);
            if (left != 8) throw new AssertionError("expected 8 wheat after feeding two cows, got " + left);
            off("auto-breed");
        });
        server.accept("kill @e[type=minecraft:cow]");

        // tool-saver: a pickaxe with few uses left is taken out of the hand while digging
        server.accept("clear @a");
        server.accept("item replace entity @a hotbar.0 with minecraft:iron_pickaxe[damage=244]");
        server.accept("setblock " + X + " " + (Y + 1) + " " + (Z + 2) + " minecraft:obsidian");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 0");
        context.waitTicks(20);
        context.runOnClient(client -> {
            client.player.getInventory().setSelectedSlot(0);
            on("tool-saver");
        });
        context.getInput().holdKey(options -> options.keyAttack);
        context.waitTicks(20);
        context.getInput().releaseKey(options -> options.keyAttack);
        context.runOnClient(client -> {
            int slot = client.player.getInventory().getSelectedSlot();
            System.out.println("VISUDO-LIFE tool-saver slot=" + slot + " saved=" + ((ToolSaverModule) Modules.get("tool-saver")).saved());
            if (slot == 0 || !client.player.getInventory().getItem(0).is(Items.IRON_PICKAXE)) throw new AssertionError("the worn pickaxe is still in the hand or gone");
            off("tool-saver");
        });

        // auto-fish: cast into a pool, wait for a real bite, reel in and cast again
        server.accept("clear @a");
        server.accept("fill " + (X - 4) + " " + (Y - 3) + " " + (Z + 3) + " " + (X + 4) + " " + (Y - 1) + " " + (Z + 8) + " minecraft:water");
        server.accept("item replace entity @a hotbar.0 with minecraft:fishing_rod[enchantments={\"minecraft:lure\":3}]");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 1.5) + " 0 25");
        context.waitTicks(20);
        context.runOnClient(client -> {
            client.player.getInventory().setSelectedSlot(0);
            on("auto-fish");
        });
        context.waitTicks(30);
        context.runOnClient(client -> {
            if (client.player.fishing == null) throw new AssertionError("auto-fish did not cast the line");
        });
        context.takeScreenshot("25-auto-fish");
        context.waitFor(client -> ((AutoFishModule) Modules.get("auto-fish")).reeled() >= 1 && client.player.fishing != null, 1200);
        context.runOnClient(client -> {
            System.out.println("VISUDO-LIFE fish reeled=" + ((AutoFishModule) Modules.get("auto-fish")).reeled());
            off("auto-fish");
            client.setScreen(new dev.visudo.client.gui.MenuScreen());
        });
        context.waitTicks(10);
        context.takeScreenshot("26-menu");
        context.runOnClient(client -> client.setScreen(null));
    }
}
