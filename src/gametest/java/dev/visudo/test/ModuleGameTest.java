package dev.visudo.test;

import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Checks the newer modules in a real world: they stay on, and water-walk, auto-ladder and boat-clutch do their job. */
@SuppressWarnings("UnstableApiUsage")
public class ModuleGameTest implements FabricClientGameTest {
    private static final String[] NEWER = {
        "tool-saver", "health-alert", "light-alert", "boat-fly", "boat-boost", "light-overlay", "inventory-hud",
        "shulker-view", "day-counter", "spider", "horse-fly", "breadcrumbs", "auto-door", "death-coords", "toggle-sneak"
    };

    private final List<String> results = new ArrayList<>();

    private static void set(ClientGameTestContext context, String name, boolean on) {
        context.runOnClient(client -> {
            Module m = Modules.get(name);
            if (m == null) throw new AssertionError("module is not registered: " + name);
            Modules.setEnabled(m, on);
        });
    }

    private void phase(String name, Runnable body) {
        try {
            body.run();
            results.add(name + "=ok");
        } catch (Throwable t) {
            results.add(name + "=FAIL(" + t.getMessage() + ")");
        }
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            java.util.function.Consumer<String> cmd = c -> world.getServer().runCommand(c);
            cmd.accept("gamemode survival @p");

            phase("stayOn", () -> {
                for (String name : NEWER) set(context, name, true);
                context.waitTicks(100);
                context.runOnClient(client -> {
                    for (String name : NEWER) {
                        if (!Modules.get(name).isEnabled()) throw new AssertionError("turned itself off: " + name);
                    }
                });
                for (String name : NEWER) set(context, name, false);
            });

            phase("waterWalk", () -> {
                cmd.accept("fill -3 149 -3 3 150 3 minecraft:stone");
                cmd.accept("fill -2 150 -2 2 150 2 minecraft:water");
                set(context, "water-walk", true);
                cmd.accept("tp @p 0.5 151.5 0.5");
                context.waitTicks(60);
                context.runOnClient(client -> {
                    double y = client.player.getY();
                    if (y < 150.6) throw new AssertionError("player sank to y=" + y);
                });
                set(context, "water-walk", false);
            });

            phase("autoLadder", () -> {
                cmd.accept("fill 20 149 -1 22 149 1 minecraft:water");
                cmd.accept("fill 20 150 1 22 185 1 minecraft:stone");
                cmd.accept("clear @p");
                cmd.accept("item replace entity @p inventory.0 with minecraft:ladder 64");
                set(context, "auto-ladder", true);
                cmd.accept("tp @p 21.5 180 0.5");
                context.waitTicks(60);
                context.runOnClient(client -> {
                    int ladders = 0;
                    for (int y = 150; y <= 180; y++) {
                        if (client.level.getBlockState(new BlockPos(21, y, 0)).is(Blocks.LADDER)) ladders++;
                    }
                    if (ladders == 0) throw new AssertionError("no ladder was placed");
                });
                set(context, "auto-ladder", false);
            });

            phase("boatClutch", () -> {
                cmd.accept("fill 37 99 -3 43 99 3 minecraft:stone");
                cmd.accept("clear @p");
                cmd.accept("effect give @p minecraft:instant_health 1 4");
                cmd.accept("item replace entity @p inventory.1 with minecraft:oak_boat");
                set(context, "boat-clutch", true);
                cmd.accept("tp @p 40.5 112 0.5");
                context.waitTicks(80);
                context.runOnClient(client -> {
                    float health = client.player.getHealth();
                    if (health < 20) throw new AssertionError("fall damage, health=" + health + " riding=" + client.player.isPassenger());
                });
                set(context, "boat-clutch", false);
            });
        }
        String summary = String.join(" | ", results);
        System.out.println("VISUDO-MOD SUMMARY " + summary);
        if (summary.contains("=FAIL")) throw new AssertionError(summary);
    }
}
