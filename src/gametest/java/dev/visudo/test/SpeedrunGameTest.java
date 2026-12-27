package dev.visudo.test;

import dev.visudo.client.army.ArmyHub;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Modules;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Speedrun bir kishilik oddiy (tabiiy) dunyoda, menyudagi tugma bilan: portal qurib Netherga o'tadi va yo'lga tushadi; Endda
 * kristallarni portlatadi. Jihozi oldindan beriladi, to'liq yo'l {@code gradle runLab} bilan sinaladi.
 */
@SuppressWarnings("UnstableApiUsage")
public class SpeedrunGameTest implements FabricClientGameTest {
    private static final String BOT = "UFQ_Worker_1";

    private interface Body {
        void run();
    }

    private ClientGameTestContext context;
    private TestSingleplayerContext world;
    private Consumer<String> cmd;
    private final List<String> results = new ArrayList<>();

    private void phase(String name, Body body) {
        String only = System.getProperty("visudo.phase", "");
        if (!only.isEmpty() && !List.of(only.split("\\+")).contains(name)) return;
        try {
            body.run();
            results.add(name + "=ok");
        } catch (Throwable t) {
            results.add(name + "=FAIL(" + t.getMessage() + ")");
            context.takeScreenshot("fail-run-" + name);
        }
        System.out.println("VISUDO-RUN " + results.get(results.size() - 1) + " " + ArmyHub.debugUnits());
    }

    private static MinecraftServer server() {
        return Minecraft.getInstance().getSingleplayerServer();
    }

    private static ServerPlayer bot() {
        return server().getPlayerList().getPlayerByName(BOT);
    }

    private int until(int max, BooleanSupplier cond) {
        boolean[] ok = new boolean[1];
        for (int t = 0; t <= max; t += 10) {
            world.getServer().runOnServer(srv -> ok[0] = cond.getAsBoolean()); // dunyo faqat o'z oqimidan o'qiladi
            if (ok[0]) return t;
            if (t % 200 == 0 && t > 0) System.out.println("VISUDO-RUN t=" + t + " " + ArmyHub.debugUnits());
            context.waitTicks(10);
        }
        return -1;
    }

    /** Kuzatuvchini bot yoniga qo'yadi va rasmga oladi. */
    private void shot(String name, double dx, double dy, double dz) {
        cmd.accept(String.format(java.util.Locale.ROOT, "execute at %s run tp @p ~%.1f ~%.1f ~%.1f facing entity %s eyes", BOT, dx, dy, dz, BOT));
        context.waitTicks(30);
        cmd.accept(String.format(java.util.Locale.ROOT, "execute at %s run tp @p ~%.1f ~%.1f ~%.1f facing entity %s eyes", BOT, dx, dy, dz, BOT));
        context.waitTicks(4);
        context.takeScreenshot(name);
    }

    private static int crystals() {
        ServerLevel end = server().getLevel(Level.END);
        return end.getEntitiesOfClass(EndCrystal.class, new AABB(-60, 0, -60, 60, 140, 60), EndCrystal::isAlive).size();
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        context = ctx;
        try (TestSingleplayerContext w = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
            s.setSeed("777");
            s.setAllowCommands(true);
            s.setDifficulty(Difficulty.NORMAL);
        }).create()) {
            world = w;
            w.getClientWorld().waitForChunksRender();
            String[] name = new String[1];
            ctx.runOnClient(c -> name[0] = c.player.getName().getString());
            cmd = line -> w.getServer().runCommand(line.replace("@p", name[0]));
            cmd.accept("time set 1000");
            cmd.accept("gamerule send_command_feedback false"); // rasmlarda chat ko'rinmasin
            cmd.accept("gamerule show_advancement_messages false");
            cmd.accept("gamemode spectator @p");
            ctx.runOnClient(c -> Modules.setEnabled(Modules.get("army"), true));
            ctx.waitTicks(20);
            ctx.runOnClient(c -> ((ActionSetting) Modules.get("army").setting("survival-ishchi")).run());
            if (until(200, () -> bot() != null) < 0) throw new AssertionError("no bot");
            for (String i : new String[] {"iron_sword", "iron_axe", "iron_pickaxe", "stone_pickaxe 2", "iron_shovel", "flint_and_steel", "shield", "water_bucket", "bucket", "cobblestone 256", "cooked_beef 32"}) {
                cmd.accept("give " + BOT + " " + i);
            }
            for (String[] a : new String[][] {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}}) {
                cmd.accept("item replace entity " + BOT + " armor." + a[0] + " with iron_" + a[1]);
            }
            phase("nether", () -> {
                // yaqinida kichik lava ko'li: portalni olmos cho'kichsiz, chelakda quyadi; daraxtlar rasmni to'smasin
                cmd.accept("execute at " + BOT + " run fill ~-12 ~ ~-12 ~16 ~14 ~14 minecraft:air");
                cmd.accept("execute at " + BOT + " positioned ~9 ~ ~ positioned over motion_blocking_no_leaves run fill ~-3 ~-2 ~-3 ~3 ~-1 ~3 minecraft:stone");
                cmd.accept("execute at " + BOT + " positioned ~9 ~ ~ positioned over motion_blocking_no_leaves run fill ~-2 ~-1 ~-2 ~2 ~-1 ~2 minecraft:lava");
                cmd.accept("execute at " + BOT + " positioned ~9 ~ ~ positioned over motion_blocking_no_leaves run fill ~-3 ~ ~-3 ~3 ~3 ~3 minecraft:air");
                ctx.waitTicks(20);
                ctx.runOnClient(c -> ((ActionSetting) Modules.get("army").setting("speedrun")).run());
                if (until(1500, () -> bot().level().getBlockStates(bot().getBoundingBox().inflate(5)).filter(b -> b.is(net.minecraft.world.level.block.Blocks.OBSIDIAN)).count() >= 5) < 0) throw new AssertionError("no obsidian");
                shot("73-speedrun-quyish", -4, 4.5, -5);
                if (until(3000, () -> bot().level().getBlockStates(bot().getBoundingBox().inflate(4)).anyMatch(b -> b.is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL))) < 0) {
                    throw new AssertionError("no portal");
                }
                shot("74-speedrun-portal", -4, 3.5, -5);
                if (until(900, () -> bot() != null && bot().level().dimension() == Level.NETHER) < 0) throw new AssertionError("not in the Nether");
                double[] from = new double[2];
                until(0, () -> {
                    from[0] = bot().getX();
                    from[1] = bot().getZ();
                    return true;
                });
                int t = until(1200, () -> bot() != null && Math.hypot(bot().getX() - from[0], bot().getZ() - from[1]) > 70);
                shot("75-speedrun-nether", -4, 3, 5);
                if (t < 0) throw new AssertionError("did not travel");
            });
            phase("crystals", () -> {
                cmd.accept("execute in minecraft:the_end run forceload add 90 -10 110 10");
                cmd.accept("execute in minecraft:the_end run fill 98 48 -2 102 48 2 minecraft:obsidian");
                cmd.accept("execute in minecraft:the_end run tp " + BOT + " 100.5 49 0.5");
                if (until(400, () -> crystals() == 10) < 0) throw new AssertionError("crystals are not there");
                int t = until(1500, () -> crystals() < 10 && bot().getY() > 74);
                shot("76-speedrun-end", 7, 5, 9);
                if (t < 0) throw new AssertionError("no crystal was destroyed");
                if (until(1500, () -> crystals() <= 8) < 0) throw new AssertionError("fewer than two crystals");
                shot("77-speedrun-kristallar", 9, 6, -8);
            });
            phase("eyes", () -> {
                cmd.accept("execute in minecraft:overworld positioned 0 0 60 positioned over motion_blocking_no_leaves run tp " + BOT + " ~ ~1 ~");
                cmd.accept("give " + BOT + " ender_pearl 14");
                cmd.accept("give " + BOT + " blaze_rod 7");
                cmd.accept("give " + BOT + " iron_sword");
                cmd.accept("give " + BOT + " iron_pickaxe");
                cmd.accept("give " + BOT + " flint_and_steel");
                int t = until(1200, () -> bot() != null && !((ServerLevel) bot().level()).getEntitiesOfClass(net.minecraft.world.entity.projectile.EyeOfEnder.class, bot().getBoundingBox().inflate(24)).isEmpty());
                shot("78-speedrun-koz", -3, 1.5, -5);
                if (t < 0) throw new AssertionError("no eye was thrown");
            });
            cmd.accept("execute in minecraft:overworld run tp @p 0 100 0");
            ctx.waitTicks(20);
            ctx.runOnClient(c -> Modules.setEnabled(Modules.get("army"), false));
            ctx.waitTicks(40);
        }
        System.out.println("VISUDO-RUN SUMMARY " + String.join(" | ", results));
        if (results.stream().anyMatch(r -> r.contains("FAIL"))) throw new AssertionError(String.join(" | ", results));
    }
}
