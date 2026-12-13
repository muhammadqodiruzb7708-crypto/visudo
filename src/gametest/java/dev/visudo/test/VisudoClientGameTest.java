package dev.visudo.test;

import dev.visudo.client.gui.MenuScreen;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Waypoints;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;

/** Starts a real client, opens a singleplayer world and checks the modules one group at a time. */
@SuppressWarnings("UnstableApiUsage")
public class VisudoClientGameTest implements FabricClientGameTest {
    private static void enable(String name) {
        Module m = Modules.get(name);
        if (m == null) throw new AssertionError("module is not registered: " + name);
        if (!Modules.setEnabled(m, true)) throw new AssertionError("module did not turn on: " + name);
    }

    private static void disable(String name) {
        Modules.setEnabled(Modules.get(name), false);
    }

    private static void stillOn(String name) {
        Module m = Modules.get(name);
        if (m == null || !m.isEnabled()) throw new AssertionError("module turned itself off (it kept failing): " + name);
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        // The CI machine renders with the CPU: cap the frame rate and view distance so the world server is not starved.
        context.runOnClient(client -> {
            client.options.framerateLimit().set(30);
            client.options.renderDistance().set(5);
        });
        context.waitTicks(5);
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getClientWorld().waitForChunksRender();
            context.takeScreenshot("01-world");

            // group 1: fullbright, zoom, auto-walk
            double[] start = new double[2];
            int[] fovBefore = new int[1];
            context.runOnClient(client -> {
                fovBefore[0] = client.options.fov().get();
                start[0] = client.player.getX();
                start[1] = client.player.getZ();
                enable("fullbright");
                enable("zoom");
                enable("auto-walk");
            });
            context.waitTicks(40);
            context.runOnClient(client -> {
                if (!client.player.hasEffect(MobEffects.NIGHT_VISION)) throw new AssertionError("fullbright: no night vision effect");
                if (client.options.fov().get() != 30) throw new AssertionError("zoom: fov is " + client.options.fov().get());
                double dx = client.player.getX() - start[0], dz = client.player.getZ() - start[1];
                double moved = Math.sqrt(dx * dx + dz * dz);
                if (moved < 1.0) throw new AssertionError("auto-walk: moved only " + moved);
                stillOn("fullbright");
                stillOn("zoom");
                stillOn("auto-walk");
                disable("auto-walk");
            });
            context.takeScreenshot("02-zoom");
            context.runOnClient(client -> {
                disable("zoom");
                disable("fullbright");
                if (client.options.fov().get() != fovBefore[0]) throw new AssertionError("zoom did not restore fov");
                if (client.player.hasEffect(MobEffects.NIGHT_VISION)) throw new AssertionError("fullbright did not clean up");
            });

            // group 2: movement and player helpers
            double[] y = new double[1];
            context.runOnClient(client -> {
                y[0] = client.player.getY();
                enable("flight");
                enable("step");
                enable("safe-walk");
                enable("auto-eat");
                enable("auto-tool");
                enable("auto-respawn");
                enable("sprint");
                client.options.keyJump.setDown(true);
            });
            context.waitTicks(30);
            context.runOnClient(client -> {
                client.options.keyJump.setDown(false);
                double rise = client.player.getY() - y[0];
                if (rise < 2.0) throw new AssertionError("flight: rose only " + rise);
            });
            context.waitTicks(20);
            context.runOnClient(client -> {
                for (String n : new String[] {"flight", "step", "safe-walk", "auto-eat", "auto-tool", "auto-respawn", "sprint"}) stillOn(n);
            });
            context.takeScreenshot("03-flying");

            context.runOnClient(client -> client.setScreen(new MenuScreen()));
            context.waitTicks(10);
            context.takeScreenshot("04-menu");
            context.runOnClient(client -> {
                System.out.println("VISUDO-TEXT smooth font loaded: " + MenuScreen.smoothFont());
                System.out.println("VISUDO-MENU " + MenuScreen.frameInfo());
            });
            context.runOnClient(client -> {
                client.setScreen(null);
                MenuScreen.expandForTest("flight");
                client.setScreen(new MenuScreen());
            });
            context.waitTicks(10);
            context.takeScreenshot("05-menu-settings");
            context.runOnClient(client -> client.setScreen(null));
            context.runOnClient(client -> {
                for (String n : new String[] {"flight", "step", "safe-walk", "auto-eat", "auto-tool", "auto-respawn", "sprint"}) disable(n);
            });

            // group 3: world modules and the HUD. The player lands first, then a pig and a dirt block are placed next to them.
            context.waitTicks(60);
            int[] at = new int[3];
            context.runOnClient(client -> {
                at[0] = client.player.getBlockX();
                at[1] = client.player.getBlockY();
                at[2] = client.player.getBlockZ();
            });
            singleplayer.getServer().runCommand("summon minecraft:pig " + (at[0] + 4) + " " + at[1] + " " + (at[2] + 3) + " {NoAI:1b,PersistenceRequired:1b}");
            singleplayer.getServer().runCommand("setblock " + (at[0] + 1) + " " + (at[1] + 1) + " " + at[2] + " minecraft:dirt");
            context.waitTicks(20);
            context.runOnClient(client -> {
                Waypoints.shared().add("uy", at[0] + 14, at[1], at[2] + 8, "overworld");
                ((BoolSetting) Modules.get("esp").setting("passive")).set(true);
                ((DoubleSetting) Modules.get("nuker").setting("radius")).set(1.6);
                ((BoolSetting) Modules.get("stats").setting("clock")).set(true);
                for (String n : new String[] {"coordinates", "esp", "nametags", "waypoints", "ore-finder", "vein-miner", "stats", "keystrokes"}) enable(n);
            });
            context.waitTicks(40);
            context.takeScreenshot("06-hud");
            context.runOnClient(client -> {
                for (String n : new String[] {"coordinates", "esp", "nametags", "waypoints", "ore-finder", "vein-miner", "stats", "keystrokes"}) stillOn(n);
                boolean seen = false;
                for (Entity e : client.level.getEntities(client.player, new AABB(client.player.blockPosition()).inflate(16))) {
                    if (e.getType() != EntityType.PIG) continue;
                    seen = true;
                    if (!e.isCurrentlyGlowing()) throw new AssertionError("esp: the pig does not glow");
                    if (!e.hasCustomName()) throw new AssertionError("nametags: the pig has no name tag");
                    System.out.println("VISUDO-WORLD pig tag: " + e.getCustomName().getString());
                }
                if (!seen) throw new AssertionError("the test pig is not on the client");
                enable("nuker");
            });
            context.waitTicks(150);
            context.runOnClient(client -> {
                stillOn("nuker");
                if (!client.level.getBlockState(new BlockPos(at[0] + 1, at[1] + 1, at[2])).isAir()) throw new AssertionError("nuker did not dig the dirt block");
                disable("nuker");
                for (String n : new String[] {"coordinates", "esp", "nametags", "waypoints", "ore-finder", "vein-miner", "stats", "keystrokes"}) disable(n);
                for (Entity e : client.level.getEntities(client.player, new AABB(client.player.blockPosition()).inflate(16))) {
                    if (e.getType() != EntityType.PIG) continue;
                    if (e.isCurrentlyGlowing()) throw new AssertionError("esp did not clean up");
                    if (e.hasCustomName()) throw new AssertionError("nametags did not clean up");
                }
                Waypoints.shared().clear();
            });
        }
    }
}
