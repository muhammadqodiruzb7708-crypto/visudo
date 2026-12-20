package dev.visudo.test;

import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.gui.MenuScreen;
import dev.visudo.core.BoolSetting;
import dev.visudo.client.modules.AutopilotModule;
import dev.visudo.client.modules.ChatMacrosModule;
import dev.visudo.client.modules.CrystalAuraModule;
import dev.visudo.client.modules.ElytraFlyModule;
import dev.visudo.client.modules.FreecamModule;
import dev.visudo.client.modules.HighwayBuilderModule;
import dev.visudo.client.modules.NotebotModule;
import dev.visudo.client.modules.KillAuraModule;
import dev.visudo.client.modules.ScaffoldModule;
import dev.visudo.client.modules.SurroundModule;
import dev.visudo.client.modules.ProfilerModule;
import dev.visudo.client.modules.EspModule;
import dev.visudo.client.modules.NametagsModule;
import dev.visudo.client.modules.TracersModule;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Macros;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Waypoints;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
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

    // ---- helpers of the army group ----

    private static com.google.gson.JsonObject armyJson(String s) {
        return com.google.gson.JsonParser.parseString(s).getAsJsonObject();
    }

    /** The units as rows: id, role, x, y, z, order, alive, label, work (a unit without a body has fewer columns and is skipped). */
    private static java.util.List<String[]> armyRows() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (String line : ArmyHub.debugUnits()) {
            String[] f = line.split(",");
            if (f.length >= 9) out.add(f);
        }
        return out;
    }

    private static int armyNear(String role, double x, double z, double tol) {
        int n = 0;
        for (String[] f : armyRows()) {
            if (!f[1].equals(role) || !f[6].equals("true")) continue;
            double dx = Double.parseDouble(f[2]) - x, dz = Double.parseDouble(f[4]) - z;
            if (Math.sqrt(dx * dx + dz * dz) <= tol) n++;
        }
        return n;
    }

    private static int armyCount(String role) {
        int n = 0;
        for (String[] f : armyRows()) if ((role == null || f[1].equals(role)) && f[6].equals("true")) n++;
        return n;
    }

    /** One HTTP call to the web console; returns the body and puts the status code into status[0]. */
    private static String armyHttp(String method, String url, String key, String body, int[] status) throws java.io.IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(4000);
        c.setReadTimeout(8000);
        if (key != null) c.setRequestProperty("X-Token", key);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (java.io.OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        status[0] = c.getResponseCode();
        java.io.InputStream in = status[0] >= 400 ? c.getErrorStream() : c.getInputStream();
        return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }

    /** A request with a Host header that is not this server's: the status line of the answer. */
    private static String armyForeignHost(int port, String key) throws java.io.IOException {
        try (java.net.Socket s = new java.net.Socket("127.0.0.1", port)) {
            s.setSoTimeout(8000);
            String req = "GET /api/state HTTP/1.1\r\nHost: evil.example\r\nX-Token: " + key + "\r\nConnection: close\r\n\r\n";
            s.getOutputStream().write(req.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(s.getInputStream(), java.nio.charset.StandardCharsets.US_ASCII));
            return r.readLine();
        }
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
            singleplayer.getServer().runCommand("setblock " + (at[0] - 9) + " " + (at[1] + 2) + " " + (at[2] - 9) + " minecraft:diamond_ore");
            context.waitTicks(20);
            context.runOnClient(client -> {
                Waypoints.shared().add("uy", at[0] + 14, at[1], at[2] + 8, "overworld");
                ((BoolSetting) Modules.get("esp").setting("passive")).set(true);
                ((DoubleSetting) Modules.get("nuker").setting("radius")).set(1.6);
                ((BoolSetting) Modules.get("stats").setting("clock")).set(true);
                for (String n : new String[] {"coordinates", "esp", "nametags", "waypoints", "ore-finder", "vein-miner", "stats", "keystrokes"}) enable(n);
            });
            singleplayer.getServer().runCommand("tp @a " + (at[0] + 0.5) + " " + at[1] + " " + (at[2] + 0.5) + " facing " + (at[0] + 4) + " " + at[1] + " " + (at[2] + 3));
            context.waitTicks(40);
            context.takeScreenshot("06-hud");
            context.runOnClient(client -> {
                for (String n : new String[] {"coordinates", "esp", "nametags", "waypoints", "ore-finder", "vein-miner", "stats", "keystrokes"}) stillOn(n);
                boolean seen = false;
                for (Entity e : client.level.getEntities(client.player, new AABB(client.player.blockPosition()).inflate(16))) {
                    if (e.getType() == EntityType.PIG) seen = true;
                }
                if (!seen) throw new AssertionError("the test pig is not on the client");
                int frames = ((EspModule) Modules.get("esp")).shown(), tags = ((NametagsModule) Modules.get("nametags")).shown();
                System.out.println("VISUDO-WORLD esp frames: " + frames + ", name tags: " + tags);
                if (frames < 1) throw new AssertionError("esp drew no frame around the test pig");
                if (tags < 1) throw new AssertionError("nametags wrote no tag above the test pig");
                var oreRows = ((dev.visudo.client.modules.OreFinderModule) Modules.get("ore-finder")).rows(client.player.getX(), client.player.getY(), client.player.getZ(), client.player.getYRot());
                System.out.println("VISUDO-WORLD ore rows: " + oreRows);
                if (oreRows.stream().noneMatch(r -> r.label().startsWith("Olmos"))) throw new AssertionError("ore-finder did not find the diamond ore 9 blocks away: " + oreRows);
                enable("nuker");
            });
            context.waitTicks(150);
            context.runOnClient(client -> {
                stillOn("nuker");
                if (!client.level.getBlockState(new BlockPos(at[0] + 1, at[1] + 1, at[2])).isAir()) throw new AssertionError("nuker did not dig the dirt block");
                disable("nuker");
                for (String n : new String[] {"coordinates", "esp", "nametags", "waypoints", "ore-finder", "vein-miner", "stats", "keystrokes"}) disable(n);
                if (((EspModule) Modules.get("esp")).shown() != 0 || ((NametagsModule) Modules.get("nametags")).shown() != 0) throw new AssertionError("esp/nametags did not clean up");
                Waypoints.shared().clear();
            });

            // group 4: inventory helpers, macros, profiler, fps-boost
            singleplayer.getServer().runCommand("clear @a");
            singleplayer.getServer().runCommand("give @a minecraft:iron_chestplate");
            singleplayer.getServer().runCommand("item replace entity @a hotbar.4 with minecraft:oak_planks 3");
            singleplayer.getServer().runCommand("item replace entity @a inventory.0 with minecraft:oak_planks 64");
            context.waitTicks(10);
            context.runOnClient(client -> {
                enable("auto-armor");
                enable("auto-replenish");
            });
            context.waitTicks(40);
            context.runOnClient(client -> {
                stillOn("auto-armor");
                stillOn("auto-replenish");
                if (client.player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) throw new AssertionError("auto-armor did not put on the chestplate");
                int planks = client.player.getInventory().getItem(4).getCount();
                if (planks <= 3) throw new AssertionError("auto-replenish did not top up the hotbar stack: " + planks);
                disable("auto-armor");
                disable("auto-replenish");
            });
            singleplayer.getServer().runCommand("clear @a");
            singleplayer.getServer().runCommand("item replace entity @a inventory.0 with minecraft:stone 10");
            singleplayer.getServer().runCommand("item replace entity @a inventory.5 with minecraft:apple 3");
            singleplayer.getServer().runCommand("item replace entity @a inventory.9 with minecraft:stone 20");
            context.waitTicks(10);
            context.runOnClient(client -> enable("inventory-sort"));
            context.waitTicks(40);
            context.runOnClient(client -> {
                if (Modules.get("inventory-sort").isEnabled()) throw new AssertionError("inventory-sort did not finish");
                var first = client.player.getInventory().getItem(9);
                var second = client.player.getInventory().getItem(10);
                if (first.getCount() != 3 || second.getCount() != 30) throw new AssertionError("inventory-sort result: " + first + " then " + second);
                Macros.shared().add("hi", -1, "salom, bu visudo sinovi");
                enable("chat-macros");
                if (!ChatMacrosModule.run("hi")) throw new AssertionError("the macro could not be sent");
                Macros.shared().clear();
                client.options.renderDistance().set(5);
                ((IntSetting) Modules.get("fps-boost").setting("render-distance")).set(3);
                enable("fps-boost");
                for (String n : new String[] {"profiler", "stats", "coordinates"}) enable(n);
            });
            context.waitTicks(40);
            context.takeScreenshot("07-profiler");
            context.runOnClient(client -> {
                for (String n : new String[] {"chat-macros", "fps-boost", "profiler", "stats", "coordinates"}) stillOn(n);
                if (client.options.renderDistance().get() != 3) throw new AssertionError("fps-boost did not lower the view distance");
                if (!client.options.particles().get().name().equals("MINIMAL")) throw new AssertionError("fps-boost did not lower the particles");
                String report = String.join(" | ", ProfilerModule.report());
                System.out.println("VISUDO-PROFILE " + report);
                if (!report.contains("stats")) throw new AssertionError("profiler report has no stats row: " + report);
                disable("fps-boost");
                if (client.options.renderDistance().get() != 5) throw new AssertionError("fps-boost did not put the view distance back");
                for (String n : new String[] {"chat-macros", "profiler", "stats", "coordinates"}) disable(n);
                ((BoolSetting) Modules.get("tracers").setting("passive")).set(true);
            });
            double[] ahead = new double[3]; // a spot 7 blocks in front of where the player looks
            context.runOnClient(client -> {
                double yaw = Math.toRadians(client.player.getYRot());
                ahead[0] = client.player.getX() - Math.sin(yaw) * 7;
                ahead[1] = client.player.getY();
                ahead[2] = client.player.getZ() + Math.cos(yaw) * 7;
            });
            singleplayer.getServer().runCommand("summon minecraft:pig " + ahead[0] + " " + ahead[1] + " " + ahead[2] + " {NoAI:1b}");
            context.waitTicks(10);
            context.runOnClient(client -> enable("tracers"));
            context.waitTicks(20);
            context.takeScreenshot("08-tracers");
            context.runOnClient(client -> {
                stillOn("tracers");
                int n = ((TracersModule) Modules.get("tracers")).shown();
                System.out.println("VISUDO-TRACERS lines drawn: " + n);
                if (n < 1) throw new AssertionError("tracers drew no line to the test pig");
                disable("tracers");
            });

            // group 5: freecam. The camera flies away from the body while the body stays where it is.
            double[] body = new double[3];
            context.runOnClient(client -> {
                body[0] = client.player.getX();
                body[1] = client.player.getY();
                body[2] = client.player.getZ();
                enable("freecam");
            });
            context.waitTicks(5);
            context.runOnClient(client -> {
                stillOn("freecam");
                if (client.getCameraEntity() == client.player) throw new AssertionError("freecam did not take the camera");
                double yaw = Math.toRadians(client.player.getYRot());
                ((FreecamModule) Modules.get("freecam")).nudge(Math.sin(yaw) * 4, 3, -Math.cos(yaw) * 4);
            });
            context.waitTicks(10);
            context.takeScreenshot("09-freecam");
            context.runOnClient(client -> {
                stillOn("freecam");
                double[] cam = ((FreecamModule) Modules.get("freecam")).position();
                if (cam == null || Math.abs(cam[1] - (body[1] + 3)) > 0.01) throw new AssertionError("the camera is not where it was moved to");
                if (Math.abs(client.player.getX() - body[0]) > 0.01 || Math.abs(client.player.getZ() - body[2]) > 0.01) throw new AssertionError("the body moved while freecam was on");
                disable("freecam");
                if (client.getCameraEntity() != client.player) throw new AssertionError("freecam did not give the camera back");
            });

            // group 6: autopilot walks to a spot behind two walls: one block high (stepped over), two blocks high (walked around)
            int[] me = new int[3];
            context.runOnClient(client -> {
                disable("flight");
                disable("auto-walk");
                me[0] = client.player.getBlockX();
                me[1] = client.player.getBlockY();
                me[2] = client.player.getBlockZ();
            });
            var srv = singleplayer.getServer();
            srv.runCommand("kill @e[type=minecraft:pig]");
            srv.runCommand("setblock " + (me[0] + 1) + " " + (me[1] + 1) + " " + me[2] + " minecraft:air");
            srv.runCommand("fill " + (me[0] + 5) + " " + me[1] + " " + (me[2] - 2) + " " + (me[0] + 5) + " " + me[1] + " " + (me[2] + 2) + " minecraft:stone");
            srv.runCommand("fill " + (me[0] + 8) + " " + me[1] + " " + (me[2] - 3) + " " + (me[0] + 8) + " " + (me[1] + 1) + " " + (me[2] + 3) + " minecraft:stone");
            context.waitTicks(10);
            context.runOnClient(client -> {
                if (!AutopilotModule.goTo(me[0] + 12, me[1], me[2])) throw new AssertionError("autopilot did not start");
            });
            context.waitTicks(45);
            context.takeScreenshot("10-autopilot");
            for (int i = 0; i < 30; i++) { // up to 600 ticks
                boolean[] running = {true};
                context.runOnClient(client -> running[0] = AutopilotModule.active());
                if (!running[0]) break;
                context.waitTicks(20);
            }
            context.runOnClient(client -> {
                String out = AutopilotModule.lastOutcome();
                double d = Math.hypot(client.player.getX() - (me[0] + 12.5), client.player.getZ() - (me[2] + 0.5));
                System.out.println("VISUDO-AUTOPILOT outcome=" + out + " distance=" + d + " replans=" + AutopilotModule.lastReplans());
                if (!out.equals("arrived")) throw new AssertionError("autopilot ended with: " + out);
                if (d > 2.0) throw new AssertionError("autopilot says it arrived but the player is " + d + " blocks away");
                if (Modules.get("autopilot").isEnabled()) throw new AssertionError("autopilot did not switch itself off");
                if (client.options.keyUp.isDown()) throw new AssertionError("the forward key is still held after the trip");
            });
            context.takeScreenshot("11-autopilot-arrived");

            // group 7: kill-aura turns towards a husk two blocks away and kills it with a diamond sword
            srv.runCommand("clear @a");
            srv.runCommand("give @a minecraft:diamond_sword");
            context.runOnClient(client -> {
                me[0] = client.player.getBlockX();
                me[1] = client.player.getBlockY();
                me[2] = client.player.getBlockZ();
            });
            srv.runCommand("summon minecraft:husk " + (me[0] - 1) + ".5 " + me[1] + " " + (me[2] + 1) + ".5 {NoAI:1b,PersistenceRequired:1b}");
            context.waitTicks(10);
            context.runOnClient(client -> enable("kill-aura"));
            context.waitTicks(12);
            context.takeScreenshot("12-kill-aura");
            context.waitTicks(100);
            context.runOnClient(client -> {
                stillOn("kill-aura");
                int hits = ((KillAuraModule) Modules.get("kill-aura")).hits();
                boolean alive = false;
                for (Entity e : client.level.getEntities(client.player, client.player.getBoundingBox().inflate(8))) {
                    if (e.getType() == EntityType.HUSK && e.isAlive()) alive = true;
                }
                System.out.println("VISUDO-KILLAURA hits=" + hits + " huskAlive=" + alive);
                if (hits < 1) throw new AssertionError("kill-aura never hit anything");
                if (alive) throw new AssertionError("the husk is still alive after the fight");
                disable("kill-aura");
            });

            // group 8: scaffold bridges a three block deep trench while the player walks east
            srv.runCommand("clear @a");
            srv.runCommand("give @a minecraft:cobblestone 64");
            context.runOnClient(client -> {
                me[0] = client.player.getBlockX();
                me[1] = client.player.getBlockY();
                me[2] = client.player.getBlockZ();
            });
            srv.runCommand("fill " + (me[0] + 2) + " " + (me[1] - 3) + " " + (me[2] - 1) + " " + (me[0] + 9) + " " + (me[1] - 1) + " " + (me[2] + 1) + " minecraft:air");
            context.waitTicks(10);
            double[] startX = new double[1];
            context.runOnClient(client -> {
                client.player.setYRot(-90f);
                client.player.setXRot(40f);
                startX[0] = client.player.getX();
                enable("scaffold");
                client.options.keyUp.setDown(true);
            });
            context.waitTicks(25);
            context.takeScreenshot("13-scaffold");
            context.waitTicks(20);
            context.runOnClient(client -> {
                client.options.keyUp.setDown(false);
                stillOn("scaffold");
                int placed = ((ScaffoldModule) Modules.get("scaffold")).placed();
                double walked = client.player.getX() - startX[0];
                System.out.println("VISUDO-SCAFFOLD placed=" + placed + " walked=" + walked + " y=" + client.player.getY() + " (ground " + me[1] + ")");
                if (placed < 4) throw new AssertionError("scaffold placed only " + placed + " blocks");
                if (walked < 5) throw new AssertionError("the player only walked " + walked + " blocks");
                if (client.player.getY() < me[1] - 0.5) throw new AssertionError("the player fell into the trench");
                if (!client.level.getBlockState(new BlockPos(me[0] + 5, me[1] - 1, me[2])).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) {
                    throw new AssertionError("there is no cobblestone in the middle of the trench");
                }
                disable("scaffold");
            });

            // group 9: surround walls the player in, and puts a broken wall back
            srv.runCommand("clear @a");
            srv.runCommand("give @a minecraft:obsidian 16");
            srv.runCommand("tp @a " + me[0] + ".5 " + me[1] + " " + (me[2] + 9) + ".5");
            context.waitTicks(20);
            context.runOnClient(client -> {
                me[0] = client.player.getBlockX();
                me[1] = client.player.getBlockY();
                me[2] = client.player.getBlockZ();
                client.player.setXRot(60f);
                enable("surround");
            });
            context.waitTicks(25);
            context.takeScreenshot("14-surround");
            context.runOnClient(client -> {
                stillOn("surround");
                int walls = ((SurroundModule) Modules.get("surround")).walls();
                System.out.println("VISUDO-SURROUND walls=" + walls);
                if (walls != 4) throw new AssertionError("surround built " + walls + " of 4 walls");
                if (!client.level.getBlockState(new BlockPos(me[0] + 1, me[1], me[2])).is(net.minecraft.world.level.block.Blocks.OBSIDIAN)) {
                    throw new AssertionError("the east wall is not obsidian");
                }
            });
            srv.runCommand("setblock " + (me[0] + 1) + " " + me[1] + " " + me[2] + " minecraft:air");
            context.waitTicks(15);
            context.runOnClient(client -> {
                int walls = ((SurroundModule) Modules.get("surround")).walls();
                if (walls != 4) throw new AssertionError("surround did not put the broken wall back (" + walls + " of 4)");
                disable("surround");
            });

            // group 10: crystal-aura. The player stands behind an obsidian wall (the blast cannot see him), a husk stands
            // next to an obsidian block on the other side: one crystal should be placed, broken, and kill the husk.
            srv.runCommand("clear @a");
            srv.runCommand("kill @e[type=minecraft:husk]");
            srv.runCommand("give @a minecraft:end_crystal 8");
            srv.runCommand("tp @a " + java.lang.String.format(java.util.Locale.ROOT, "%.1f", me[0] - 14 + 0.5) + " " + me[1] + " " + java.lang.String.format(java.util.Locale.ROOT, "%.1f", me[2] + 0.5));
            context.waitTicks(25);
            context.runOnClient(client -> {
                me[0] = client.player.getBlockX();
                me[1] = client.player.getBlockY();
                me[2] = client.player.getBlockZ();
                client.player.setYRot(-90f);
                client.player.setXRot(10f);
            });
            srv.runCommand("fill " + (me[0] + 1) + " " + me[1] + " " + (me[2] - 2) + " " + (me[0] + 1) + " " + (me[1] + 2) + " " + (me[2] + 2) + " minecraft:obsidian");
            srv.runCommand("setblock " + (me[0] + 3) + " " + (me[1] - 1) + " " + me[2] + " minecraft:obsidian");
            srv.runCommand("summon minecraft:husk " + java.lang.String.format(java.util.Locale.ROOT, "%.1f", me[0] + 4 + 0.5) + " " + me[1] + " " + java.lang.String.format(java.util.Locale.ROOT, "%.1f", me[2] + 0.5) + " {NoAI:1b,PersistenceRequired:1b}");
            context.waitTicks(15);
            float[] healthBefore = new float[1];
            context.runOnClient(client -> {
                healthBefore[0] = client.player.getHealth();
                enable("crystal-aura");
            });
            context.waitTicks(40);
            context.takeScreenshot("15-crystal-aura");
            context.waitTicks(20);
            context.runOnClient(client -> {
                stillOn("crystal-aura");
                CrystalAuraModule aura = (CrystalAuraModule) Modules.get("crystal-aura");
                boolean alive = false;
                for (Entity e : client.level.getEntities(client.player, client.player.getBoundingBox().inflate(10))) {
                    if (e.getType() == EntityType.HUSK && e.isAlive()) alive = true;
                }
                System.out.println("VISUDO-CRYSTAL places=" + aura.places() + " breaks=" + aura.breaks() + " huskAlive=" + alive
                    + " health " + healthBefore[0] + " -> " + client.player.getHealth());
                if (aura.places() < 1) throw new AssertionError("crystal-aura never placed a crystal");
                if (aura.breaks() < 1) throw new AssertionError("crystal-aura never broke a crystal");
                if (alive) throw new AssertionError("the husk survived the crystal");
                if (client.player.getHealth() < healthBefore[0] - 6) throw new AssertionError("crystal-aura hurt the player too much");
                disable("crystal-aura");
            });

            // group 11: elytra-fly. The player falls from 80 blocks up wearing an elytra: the module starts the glide, the keys
            // steer it (forward = about 1 block per tick east), no key = hover, a wall ahead = stops in front of it,
            // and in the plain mode a firework rocket is used by itself.
            srv.runCommand("clear @a");
            srv.runCommand("kill @e[type=minecraft:husk]");
            srv.runCommand("kill @e[type=minecraft:end_crystal]");
            srv.runCommand("item replace entity @a armor.chest with minecraft:elytra");
            srv.runCommand("give @a minecraft:firework_rocket 8");
            double[] home = new double[3];
            context.runOnClient(client -> {
                home[0] = client.player.getX();
                home[1] = client.player.getY();
                home[2] = client.player.getZ();
            });
            srv.runCommand("tp @a " + java.lang.String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", home[0], home[1] + 80, home[2]));
            context.waitTicks(4);
            context.runOnClient(client -> {
                client.player.setYRot(-90f);
                client.player.setXRot(0f);
                enable("elytra-fly");
            });
            context.waitTicks(25);
            context.runOnClient(client -> {
                stillOn("elytra-fly");
                System.out.println("VISUDO-ELYTRA takeoff flying=" + client.player.isFallFlying() + " y=" + client.player.getY());
                if (!client.player.isFallFlying()) throw new AssertionError("elytra-fly did not start the glide");
            });
            context.takeScreenshot("16-elytra-takeoff");

            double[] p0 = new double[3];
            double[] p1 = new double[3];
            context.runOnClient(client -> {
                p0[0] = client.player.getX();
                p0[1] = client.player.getY();
                p0[2] = client.player.getZ();
                client.options.keyUp.setDown(true);
            });
            context.waitTicks(40);
            context.runOnClient(client -> {
                p1[0] = client.player.getX();
                p1[1] = client.player.getY();
                p1[2] = client.player.getZ();
                ElytraFlyModule fly = (ElytraFlyModule) Modules.get("elytra-fly");
                System.out.println("VISUDO-ELYTRA forward dx=" + (p1[0] - p0[0]) + " dy=" + (p1[1] - p0[1]) + " dz=" + (p1[2] - p0[2])
                    + " speed=" + fly.lastSpeed() + " steered=" + fly.steered());
                if (!client.player.isFallFlying()) throw new AssertionError("the glide ended during the flight");
                double dx = p1[0] - p0[0];
                if (dx < 25 || dx > 45) throw new AssertionError("forward flight went " + dx + " blocks in 40 ticks, expected 25-45");
                if (Math.abs(p1[1] - p0[1]) > 4) throw new AssertionError("flight was not level: dy=" + (p1[1] - p0[1]));
                if (Math.abs(p1[2] - p0[2]) > 2) throw new AssertionError("flight drifted sideways: dz=" + (p1[2] - p0[2]));
            });
            context.takeScreenshot("17-elytra-fly");

            double[] h0 = new double[3];
            double[] h1 = new double[3];
            context.runOnClient(client -> client.options.keyUp.setDown(false));
            context.waitTicks(25);
            context.runOnClient(client -> {
                h0[0] = client.player.getX();
                h0[1] = client.player.getY();
                h0[2] = client.player.getZ();
            });
            context.waitTicks(10);
            context.runOnClient(client -> {
                h1[0] = client.player.getX();
                h1[1] = client.player.getY();
                h1[2] = client.player.getZ();
                double moved = Math.sqrt(Math.pow(h1[0] - h0[0], 2) + Math.pow(h1[2] - h0[2], 2));
                System.out.println("VISUDO-ELYTRA hover moved=" + moved + " dy=" + (h1[1] - h0[1]));
                if (!client.player.isFallFlying()) throw new AssertionError("the glide ended while hovering");
                if (moved > 0.5) throw new AssertionError("hover drifted " + moved + " blocks in 10 ticks");
                if (Math.abs(h1[1] - h0[1]) > 1.0) throw new AssertionError("hover sank/rose " + (h1[1] - h0[1]) + " blocks in 10 ticks");
            });

            // a 13 x 13 obsidian wall 26 blocks ahead: the crash guard must stop the player in front of it, unhurt
            int wx = (int) Math.floor(h1[0]) + 26, wy = (int) Math.floor(h1[1]), wz = (int) Math.floor(h1[2]);
            srv.runCommand("fill " + wx + " " + (wy - 6) + " " + (wz - 6) + " " + wx + " " + (wy + 6) + " " + (wz + 6) + " minecraft:obsidian");
            context.waitTicks(5);
            float[] hp = new float[1];
            context.runOnClient(client -> {
                hp[0] = client.player.getHealth();
                client.options.keyUp.setDown(true);
            });
            context.waitTicks(75);
            context.runOnClient(client -> {
                ElytraFlyModule fly = (ElytraFlyModule) Modules.get("elytra-fly");
                double x = client.player.getX();
                System.out.println("VISUDO-ELYTRA wall x=" + x + " wallX=" + wx + " gap=" + (wx - x) + " braked=" + fly.braked()
                    + " health " + hp[0] + " -> " + client.player.getHealth());
                if (!client.player.isFallFlying()) throw new AssertionError("the glide ended at the wall");
                if (x > wx - 1.0) throw new AssertionError("the player got to " + x + " but the wall is at " + wx);
                if (x < h1[0] + 8) throw new AssertionError("the player barely moved towards the wall: " + (x - h1[0]));
                if (fly.braked() < 1) throw new AssertionError("crash guard never braked");
                if (client.player.getHealth() < hp[0]) throw new AssertionError("the player was hurt at the wall");
            });
            context.takeScreenshot("18-elytra-wall");

            // plain mode: vanilla physics, a firework rocket is used by itself when forward is held and the glide is slow
            srv.runCommand("fill " + wx + " " + (wy - 6) + " " + (wz - 6) + " " + wx + " " + (wy + 6) + " " + (wz + 6) + " minecraft:air");
            context.waitTicks(5);
            double[] r0 = new double[3];
            context.runOnClient(client -> {
                Module m = Modules.get("elytra-fly");
                if (!m.setting("mode").parse("Oddiy")) throw new AssertionError("mode Oddiy was refused");
                if (!m.setting("rocket-speed").parse("2.0")) throw new AssertionError("rocket-speed 2.0 was refused");
                r0[0] = client.player.getX();
                r0[1] = client.player.getY();
                r0[2] = client.player.getZ();
            });
            context.waitTicks(35);
            context.runOnClient(client -> {
                ElytraFlyModule fly = (ElytraFlyModule) Modules.get("elytra-fly");
                double dx = client.player.getX() - r0[0];
                System.out.println("VISUDO-ELYTRA plain rockets=" + fly.rockets() + " dx=" + dx + " speed=" + fly.lastSpeed());
                if (fly.rockets() < 1) throw new AssertionError("plain mode never used a firework rocket");
                if (dx < 10) throw new AssertionError("with rockets the player only went " + dx + " blocks");
                client.options.keyUp.setDown(false);
                disable("elytra-fly");
            });
            srv.runCommand("tp @a " + java.lang.String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f", home[0], home[1], home[2]));
            srv.runCommand("item replace entity @a armor.chest with minecraft:air");
            srv.runCommand("clear @a");
            context.waitTicks(20);

            // group 12: highway-builder. East of the player the floor is dug away, two stone obstacles stand in the way
            // (a block of stone and a wall) and one stone hangs at the top of the free space. The module has to dig
            // and fill the 4 wide road with rails for 9 slices and walk along it.
            srv.runCommand("clear @a");
            srv.runCommand("give @a minecraft:diamond_pickaxe");
            srv.runCommand("give @a minecraft:cobblestone 64");
            int[] hw = new int[3];
            context.runOnClient(client -> {
                hw[0] = (int) Math.floor(home[0]);
                hw[1] = (int) Math.floor(home[1]);
                hw[2] = (int) Math.floor(home[2]) + 30;
            });
            srv.runCommand("tp @a " + (hw[0] + 0.5) + " " + hw[1] + " " + (hw[2] + 0.5));
            context.waitTicks(25);
            srv.runCommand("fill " + hw[0] + " " + hw[1] + " " + (hw[2] - 4) + " " + (hw[0] + 12) + " " + (hw[1] + 4) + " " + (hw[2] + 4) + " minecraft:air");
            srv.runCommand("fill " + (hw[0] + 1) + " " + (hw[1] - 1) + " " + (hw[2] - 3) + " " + (hw[0] + 12) + " " + (hw[1] - 1) + " " + (hw[2] + 3) + " minecraft:air");
            srv.runCommand("fill " + (hw[0] + 3) + " " + hw[1] + " " + hw[2] + " " + (hw[0] + 4) + " " + (hw[1] + 1) + " " + (hw[2] + 1) + " minecraft:stone");
            srv.runCommand("fill " + (hw[0] + 6) + " " + hw[1] + " " + (hw[2] - 1) + " " + (hw[0] + 6) + " " + (hw[1] + 2) + " " + (hw[2] + 2) + " minecraft:stone");
            srv.runCommand("setblock " + (hw[0] + 8) + " " + (hw[1] + 3) + " " + hw[2] + " minecraft:stone");
            context.waitTicks(10);
            context.runOnClient(client -> {
                client.player.setYRot(-90f);
                client.player.setXRot(0f);
                Module m = Modules.get("highway-builder");
                if (!m.setting("length").parse("9")) throw new AssertionError("length 9 was refused");
                enable("highway-builder");
            });
            for (int i = 0; i < 90; i++) { // up to 1800 ticks
                boolean[] over = {false};
                context.runOnClient(client -> over[0] = !Modules.get("highway-builder").isEnabled());
                if (over[0]) break;
                context.waitTicks(20);
            }
            context.runOnClient(client -> {
                HighwayBuilderModule hb = (HighwayBuilderModule) Modules.get("highway-builder");
                int bad = 0;
                for (int k = 0; k < 9; k++) {
                    for (int j = -1; j <= 2; j++) {
                        boolean rail = j == -1 || j == 2;
                        int x = hw[0] + k, z = hw[2] + j;
                        if (client.level.getBlockState(new BlockPos(x, hw[1] - 1, z)).isAir()) bad++;
                        if (rail && client.level.getBlockState(new BlockPos(x, hw[1], z)).isAir()) bad++;
                        for (int yy = hw[1] + (rail ? 1 : 0); yy <= hw[1] + 3; yy++) {
                            if (!client.level.getBlockState(new BlockPos(x, yy, z)).isAir()) bad++;
                        }
                    }
                }
                System.out.println("VISUDO-HIGHWAY finished=" + hb.finished() + " mismatches=" + bad + " placed=" + hb.placed() + " dug=" + hb.dug()
                    + " playerX=" + client.player.getX() + " startX=" + hw[0]);
                if (!hb.finished()) throw new AssertionError("highway-builder did not finish the road");
                if (bad != 0) throw new AssertionError("the road has " + bad + " cells that are not as planned");
                if (client.player.getX() < hw[0] + 7.5) throw new AssertionError("the builder did not walk along the road: x=" + client.player.getX());
                if (client.options.keyUp.isDown()) throw new AssertionError("the forward key is still held after the road was done");
                client.player.setYRot(90f);
                client.player.setXRot(15f);
            });
            context.takeScreenshot("19-highway");

            // group 13: notebot. Five note blocks (three harp, a bass drum on stone, a bass on planks) around the player,
            // a six note song written to the songs folder: the blocks must end up tuned and every note must be hit.
            srv.runCommand("clear @a");
            int[] nb = new int[3];
            context.runOnClient(client -> {
                nb[0] = hw[0];
                nb[1] = hw[1];
                nb[2] = hw[2] + 25;
            });
            srv.runCommand("tp @a " + (nb[0] + 0.5) + " " + nb[1] + " " + (nb[2] + 0.5));
            context.waitTicks(25);
            srv.runCommand("fill " + (nb[0] - 1) + " " + nb[1] + " " + (nb[2] - 3) + " " + (nb[0] + 5) + " " + (nb[1] + 3) + " " + (nb[2] + 3) + " minecraft:air");
            srv.runCommand("setblock " + (nb[0] + 2) + " " + (nb[1] - 1) + " " + (nb[2] - 1) + " minecraft:stone");
            srv.runCommand("setblock " + (nb[0] + 3) + " " + (nb[1] - 1) + " " + (nb[2] + 1) + " minecraft:oak_planks");
            srv.runCommand("setblock " + (nb[0] + 1) + " " + nb[1] + " " + (nb[2] + 1) + " minecraft:note_block[instrument=harp,note=0]");
            srv.runCommand("setblock " + (nb[0] + 2) + " " + nb[1] + " " + (nb[2] + 1) + " minecraft:note_block[instrument=harp,note=0]");
            srv.runCommand("setblock " + (nb[0] + 1) + " " + nb[1] + " " + (nb[2] - 1) + " minecraft:note_block[instrument=harp,note=0]");
            srv.runCommand("setblock " + (nb[0] + 2) + " " + nb[1] + " " + (nb[2] - 1) + " minecraft:note_block[instrument=basedrum,note=0]");
            srv.runCommand("setblock " + (nb[0] + 3) + " " + nb[1] + " " + (nb[2] + 1) + " minecraft:note_block[instrument=bass,note=0]");
            context.waitTicks(10);
            context.runOnClient(client -> {
                try {
                    java.nio.file.Files.createDirectories(NotebotModule.songsDir());
                    dev.visudo.core.NbsSong song = new dev.visudo.core.NbsSong("test", "visudo", 20.0, java.util.List.of(
                        new dev.visudo.core.NbsSong.Note(0, 0, 45), new dev.visudo.core.NbsSong.Note(2, 0, 49),
                        new dev.visudo.core.NbsSong.Note(4, 0, 52), new dev.visudo.core.NbsSong.Note(4, 2, 39),
                        new dev.visudo.core.NbsSong.Note(6, 1, 36), new dev.visudo.core.NbsSong.Note(8, 0, 45)), 16);
                    java.nio.file.Files.write(NotebotModule.songsDir().resolve("test.nbs"), song.encode());
                } catch (java.io.IOException e) {
                    throw new AssertionError("could not write the test song: " + e);
                }
                if (!NotebotModule.songs().contains("test")) throw new AssertionError("the test song is not listed");
                if (!NotebotModule.play("test")) throw new AssertionError("notebot did not start");
            });
            for (int i = 0; i < 40; i++) { // up to 800 ticks
                boolean[] over = {false};
                context.runOnClient(client -> over[0] = !Modules.get("notebot").isEnabled());
                if (over[0]) break;
                context.waitTicks(20);
            }
            context.runOnClient(client -> {
                NotebotModule bot = (NotebotModule) Modules.get("notebot");
                java.util.List<Integer> harp = new java.util.ArrayList<>();
                int drum = -1, bass = -1;
                int[][] spots = {{1, 1}, {2, 1}, {1, -1}};
                for (int[] sp : spots) {
                    BlockState st = client.level.getBlockState(new BlockPos(nb[0] + sp[0], nb[1], nb[2] + sp[1]));
                    harp.add(st.getValue(BlockStateProperties.NOTE));
                }
                drum = client.level.getBlockState(new BlockPos(nb[0] + 2, nb[1], nb[2] - 1)).getValue(BlockStateProperties.NOTE);
                bass = client.level.getBlockState(new BlockPos(nb[0] + 3, nb[1], nb[2] + 1)).getValue(BlockStateProperties.NOTE);
                java.util.Collections.sort(harp);
                System.out.println("VISUDO-NOTEBOT finished=" + bot.finished() + " played=" + bot.played() + " clicks=" + bot.clicks()
                    + " harp=" + harp + " drum=" + drum + " bass=" + bass);
                if (!bot.finished()) throw new AssertionError("notebot did not play the song to its end");
                if (!harp.equals(java.util.List.of(12, 16, 19))) throw new AssertionError("harp blocks are tuned to " + harp + ", expected [12, 16, 19]");
                if (drum != 6) throw new AssertionError("the bass drum block is tuned to " + drum + ", expected 6");
                if (bass != 3) throw new AssertionError("the bass block is tuned to " + bass + ", expected 3");
                if (bot.played() != 6) throw new AssertionError("notebot hit " + bot.played() + " times, expected 6");
            });

            // group 14: army. The units are real (server-side) players. Two soldiers, an archer and two workers are
            // spawned, walk to a spot, kill a spider that stands still, two workers build a 3x3 stone platform from the
            // player's inventory and dig a dirt patch (the drops go to the player). The same is reachable from the web console.
            srv.runCommand("clear @a");
            srv.runCommand("kill @e[type=!minecraft:player]");
            srv.runCommand("give @a minecraft:stone 64");
            int[] ar = new int[3];
            context.runOnClient(client -> {
                ar[0] = nb[0];
                ar[1] = nb[1];
                ar[2] = nb[2] + 30;
            });
            srv.runCommand("tp @a " + (ar[0] + 0.5) + " " + ar[1] + " " + (ar[2] + 0.5));
            context.waitTicks(25);
            srv.runCommand("fill " + (ar[0] - 12) + " " + ar[1] + " " + (ar[2] - 12) + " " + (ar[0] + 20) + " " + (ar[1] + 5) + " " + (ar[2] + 12) + " minecraft:air");
            context.waitTicks(10);
            context.runOnClient(client -> enable("army"));
            context.waitTicks(20);
            int[] arPort = new int[1];
            String[] arKey = new String[1];
            context.runOnClient(client -> {
                stillOn("army");
                if (!ArmyHub.isRunning()) throw new AssertionError("the army hub did not start");
                arPort[0] = ArmyHub.webPort();
                arKey[0] = ArmyHub.webToken();
                if (arPort[0] <= 0 || arKey[0] == null) throw new AssertionError("the web console did not start");
                ArmyHub.submit(armyJson("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":2}"));
                ArmyHub.submit(armyJson("{\"type\":\"spawn\",\"role\":\"archer\",\"count\":1}"));
                ArmyHub.submit(armyJson("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":2}"));
            });
            context.waitTicks(40);
            context.runOnClient(client -> {
                System.out.println("VISUDO-ARMY spawned soldiers=" + armyCount("soldier") + " archers=" + armyCount("archer") + " workers=" + armyCount("worker")
                    + " port=" + arPort[0]);
                if (armyCount("soldier") != 2 || armyCount("archer") != 1 || armyCount("worker") != 2) {
                    throw new AssertionError("the army was not spawned: " + ArmyHub.debugUnits());
                }
                // They must be players: named UFQ_..., in the tab list, and seen as other players by this client.
                int named = 0;
                for (String[] f : armyRows()) if (f.length >= 10 && f[9].startsWith("UFQ_")) named++;
                int tab = 0;
                for (net.minecraft.client.multiplayer.PlayerInfo pi : client.getConnection().getOnlinePlayers()) if (pi.getProfile().name().startsWith("UFQ_")) tab++;
                int seen = 0;
                for (net.minecraft.world.entity.player.Player pl : client.level.players()) if (pl.getGameProfile().name().startsWith("UFQ_")) seen++;
                System.out.println("VISUDO-ARMY players named=" + named + " tab=" + tab + " seen=" + seen);
                if (named != 5) throw new AssertionError("units are not named UFQ_...: " + ArmyHub.debugUnits());
                if (tab != 5) throw new AssertionError("the bots are not in the tab list: " + tab);
            });
            context.takeScreenshot("20-army-spawned");

            // soldiers walk 14 blocks east
            double arGoalX = ar[0] + 14.5, arGoalZ = ar[2] + 0.5;
            context.runOnClient(client -> ArmyHub.submit(armyJson("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"role:soldier\",\"at\":[" + arGoalX + "," + arGoalZ + "]}")));
            int arMoveTicks = 0;
            for (int i = 0; i < 25; i++) { // up to 500 ticks
                boolean[] there = {false};
                context.runOnClient(client -> there[0] = armyNear("soldier", arGoalX, arGoalZ, 4.0) == 2);
                if (there[0]) break;
                context.waitTicks(20);
                arMoveTicks += 20;
            }
            int arMoveTicksDone = arMoveTicks;
            context.runOnClient(client -> {
                System.out.println("VISUDO-ARMY move ticks~" + arMoveTicksDone + " near=" + armyNear("soldier", arGoalX, arGoalZ, 4.0) + " units=" + ArmyHub.debugUnits());
                if (armyNear("soldier", arGoalX, arGoalZ, 4.0) != 2) throw new AssertionError("the soldiers did not reach the spot: " + ArmyHub.debugUnits());
            });

            // a spider that cannot move stands ten blocks away: attack-move makes the soldiers go and kill it
            double arSpiderX = ar[0] + 14.5, arSpiderZ = ar[2] + 10.5;
            srv.runCommand("summon minecraft:spider " + java.lang.String.format(java.util.Locale.ROOT, "%.1f", arSpiderX) + " " + ar[1] + " "
                + java.lang.String.format(java.util.Locale.ROOT, "%.1f", arSpiderZ) + " {NoAI:1b,PersistenceRequired:1b}");
            context.waitTicks(10);
            context.runOnClient(client -> ArmyHub.submit(armyJson("{\"type\":\"order\",\"kind\":\"attack_move\",\"units\":\"role:soldier\",\"at\":[" + arSpiderX + "," + arSpiderZ + "]}")));
            boolean[] arSpiderAlive = {true};
            for (int i = 0; i < 30; i++) { // up to 600 ticks
                context.runOnClient(client -> {
                    boolean alive = false;
                    AABB box = new AABB(arSpiderX - 3, ar[1] - 2, arSpiderZ - 3, arSpiderX + 3, ar[1] + 4, arSpiderZ + 3);
                    for (Entity e : client.level.getEntities(client.player, box)) {
                        if (e.getType() == EntityType.SPIDER && e.isAlive()) alive = true;
                    }
                    arSpiderAlive[0] = alive;
                });
                if (!arSpiderAlive[0]) break;
                context.waitTicks(20);
            }
            context.runOnClient(client -> {
                System.out.println("VISUDO-ARMY fight spiderAlive=" + arSpiderAlive[0] + " units=" + ArmyHub.debugUnits());
                if (arSpiderAlive[0]) throw new AssertionError("the soldiers did not kill the spider");
                if (armyCount("soldier") != 2) throw new AssertionError("a soldier died in the fight against a motionless spider");
            });

            // the web console: state with the key, refused without it, refused with a foreign Host, a command through POST
            int[] arCode = new int[1];
            String arState = "";
            String arNoKey = "";
            String arPost = "";
            String arHostLine = "";
            String arPage = "";
            try {
                String base = "http://127.0.0.1:" + arPort[0];
                arState = armyHttp("GET", base + "/api/state", arKey[0], null, arCode);
                int codeState = arCode[0];
                armyHttp("GET", base + "/api/state", null, null, arCode);
                int codeNoKey = arCode[0];
                arPage = armyHttp("GET", base + "/", null, null, arCode);
                int codePage = arCode[0];
                arHostLine = armyForeignHost(arPort[0], arKey[0]);
                arPost = armyHttp("POST", base + "/api/command", arKey[0], "{\"type\":\"select\",\"mode\":\"set\",\"units\":\"role:worker\"}", arCode);
                int codePost = arCode[0];
                System.out.println("VISUDO-ARMY web state=" + codeState + " noKey=" + codeNoKey + " page=" + codePage + " foreignHost=[" + arHostLine + "] post=" + codePost);
                if (codeState != 200) throw new AssertionError("GET /api/state with the key answered " + codeState);
                if (codeNoKey != 401) throw new AssertionError("GET /api/state without the key answered " + codeNoKey + ", expected 401");
                if (codePage != 200 || !arPage.contains("<html")) throw new AssertionError("the page was not served: " + codePage);
                if (arHostLine == null || !arHostLine.contains("403")) throw new AssertionError("a foreign Host header was not refused: " + arHostLine);
                if (codePost != 200 || !arPost.contains("\"ok\":true")) throw new AssertionError("POST /api/command answered " + codePost + " " + arPost);
            } catch (java.io.IOException e) {
                throw new AssertionError("web console is not reachable: " + e);
            }
            com.google.gson.JsonObject arJson = armyJson(arState);
            int arListed = arJson.getAsJsonArray("units").size();
            System.out.println("VISUDO-ARMY web units=" + arListed + " owner=" + arJson.has("owner"));
            if (arListed != 5) throw new AssertionError("the web state lists " + arListed + " units, expected 5");
            if (!arJson.has("owner")) throw new AssertionError("the web state has no owner");

            // build: two workers put a 3x3 stone platform at the player's feet level, 4 blocks east and 6 north
            int arBx = ar[0] + 4, arBz = ar[2] - 6;
            context.runOnClient(client -> ArmyHub.submit(armyJson("{\"type\":\"mission\",\"preset\":\"build\",\"box\":[" + arBx + "," + ar[1] + "," + arBz + ","
                + (arBx + 2) + "," + ar[1] + "," + (arBz + 2) + "],\"block\":\"stone\",\"shape\":\"solid\",\"workers\":2,\"clear\":true}")));
            int[] arPlaced = new int[1];
            for (int i = 0; i < 40; i++) { // up to 800 ticks
                context.runOnClient(client -> {
                    int n = 0;
                    for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++) {
                        if (client.level.getBlockState(new BlockPos(arBx + dx, ar[1], arBz + dz)).is(net.minecraft.world.level.block.Blocks.STONE)) n++;
                    }
                    arPlaced[0] = n;
                });
                if (arPlaced[0] == 9) break;
                if (i % 5 == 4) {
                    int placedNow = arPlaced[0];
                    context.runOnClient(client -> System.out.println("VISUDO-ARMY build-progress placed=" + placedNow + " units=" + ArmyHub.debugUnits()));
                }
                context.waitTicks(20);
            }
            try {
                String missionsNow = armyHttp("GET", "http://127.0.0.1:" + arPort[0] + "/api/state", arKey[0], null, arCode);
                System.out.println("VISUDO-ARMY build-missions " + armyJson(missionsNow).getAsJsonArray("missions"));
                System.out.println("VISUDO-ARMY build-log " + armyJson(missionsNow).getAsJsonArray("log"));
            } catch (java.io.IOException e) {
                throw new AssertionError("web console is not reachable: " + e);
            }
            context.takeScreenshot("21-army-build");
            context.runOnClient(client -> {
                System.out.println("VISUDO-ARMY build placed=" + arPlaced[0] + " units=" + ArmyHub.debugUnits());
                if (arPlaced[0] != 9) throw new AssertionError("the workers built " + arPlaced[0] + " of 9 blocks");
            });

            // mine: a 2x2 dirt patch is dug away, the drops land in the player's inventory
            int arMx = ar[0] + 4, arMz = ar[2] + 6;
            srv.runCommand("fill " + arMx + " " + ar[1] + " " + arMz + " " + (arMx + 1) + " " + ar[1] + " " + (arMz + 1) + " minecraft:dirt");
            context.waitTicks(10);
            context.runOnClient(client -> ArmyHub.submit(armyJson("{\"type\":\"mission\",\"preset\":\"clear\",\"box\":[" + arMx + "," + ar[1] + "," + arMz + ","
                + (arMx + 1) + "," + ar[1] + "," + (arMz + 1) + "],\"workers\":2}")));
            int[] arLeft = new int[1];
            for (int i = 0; i < 40; i++) { // up to 800 ticks
                context.runOnClient(client -> {
                    int n = 0;
                    for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
                        if (!client.level.getBlockState(new BlockPos(arMx + dx, ar[1], arMz + dz)).isAir()) n++;
                    }
                    arLeft[0] = n;
                });
                if (arLeft[0] == 0) break;
                context.waitTicks(20);
            }
            context.waitTicks(20);
            int[] arDirt = new int[1];
            int[] arStone = new int[2];
            context.runOnClient(client -> {
                int n = 0, stone = 0, cobble = 0;
                for (int s = 0; s < client.player.getInventory().getContainerSize(); s++) {
                    var st = client.player.getInventory().getItem(s);
                    if (st.is(net.minecraft.world.item.Items.DIRT)) n += st.getCount();
                    if (st.is(net.minecraft.world.item.Items.STONE)) stone += st.getCount();
                    if (st.is(net.minecraft.world.item.Items.COBBLESTONE)) cobble += st.getCount();
                }
                arDirt[0] = n;
                arStone[0] = stone;
                arStone[1] = cobble;
                System.out.println("VISUDO-ARMY mine left=" + arLeft[0] + " dirtInInventory=" + n + " stone=" + stone + " cobblestone=" + cobble + " units=" + ArmyHub.debugUnits());
                if (arLeft[0] != 0) throw new AssertionError("the workers left " + arLeft[0] + " of 4 dirt blocks");
            });
            if (arDirt[0] < 1) throw new AssertionError("the dug dirt did not reach the player's inventory");
            // the platform is built once: nine stones used, nothing dug up again (the reviewer must not "clear" what was just built)
            if (arStone[0] != 55 || arStone[1] != 0) throw new AssertionError("the platform was not built exactly once: stone=" + arStone[0] + " cobblestone=" + arStone[1]);

            // both missions must be reported as finished by the scheduler
            String arEnd = "";
            for (int i = 0; i < 10; i++) {
                try {
                    arEnd = armyHttp("GET", "http://127.0.0.1:" + arPort[0] + "/api/state", arKey[0], null, arCode);
                } catch (java.io.IOException e) {
                    throw new AssertionError("web console is not reachable: " + e);
                }
                int running = 0, done = 0;
                for (com.google.gson.JsonElement m : armyJson(arEnd).getAsJsonArray("missions")) {
                    String status = m.getAsJsonObject().get("status").getAsString();
                    if (status.equals("running")) running++;
                    if (status.equals("done")) done++;
                }
                if (running == 0) {
                    System.out.println("VISUDO-ARMY missions done=" + done);
                    if (done != 2) throw new AssertionError("expected two finished missions, got " + done + ": " + arEnd);
                    break;
                }
                if (i == 9) throw new AssertionError("a mission is still running: " + arEnd);
                context.waitTicks(20);
            }
            context.takeScreenshot("22-army");

            // disbanding removes the mobs, turning the module off closes the web console
            context.runOnClient(client -> ArmyHub.submit(armyJson("{\"type\":\"disband\",\"units\":\"all\"}")));
            context.waitTicks(40);
            context.runOnClient(client -> {
                System.out.println("VISUDO-ARMY disband units=" + ArmyHub.unitCount());
                if (ArmyHub.unitCount() != 0) throw new AssertionError("units remain after disband: " + ArmyHub.debugUnits());
                disable("army");
            });
            context.waitTicks(20);
            context.runOnClient(client -> {
                System.out.println("VISUDO-ARMY off running=" + ArmyHub.isRunning() + " port=" + ArmyHub.webPort());
                if (ArmyHub.isRunning()) throw new AssertionError("the army hub is still running after the module was turned off");
                if (ArmyHub.webPort() != -1) throw new AssertionError("the web console is still open after the module was turned off");
            });
            context.waitTicks(5);

            // group 15: what group 14 does not reach (bow, walking mob, follow/guard/patrol, death, off/on, house, assault, wand)
            ArmyGroup2.run(context, s -> srv.runCommand(s), ar[0], ar[1], ar[2]);
        }
    }
}
