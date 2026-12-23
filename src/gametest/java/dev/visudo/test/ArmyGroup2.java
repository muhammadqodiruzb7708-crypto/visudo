package dev.visudo.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.visudo.client.army.ArmyHub;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The second army group: what group 14 does not reach. Archers with a bow, a mob that walks, follow / guard / patrol,
 * a unit that dies, the module turned off and on with units alive, the house and assault and guard-post missions and the
 * wand. Every part is a "phase": a failure is recorded and the next phase still runs, so one CI run shows everything.
 */
@SuppressWarnings("UnstableApiUsage")
final class ArmyGroup2 {
    private interface Body {
        void run() throws Exception;
    }

    private final ClientGameTestContext context;
    private final Consumer<String> cmd;
    private final int ax;
    private final int ay;
    private final int az;
    private final List<String> results = new ArrayList<>();
    private String me = "";

    private ArmyGroup2(ClientGameTestContext context, Consumer<String> cmd, int ax, int ay, int az) {
        this.context = context;
        this.cmd = cmd;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
    }

    static void run(ClientGameTestContext context, Consumer<String> cmd, int ax, int ay, int az) {
        new ArmyGroup2(context, cmd, ax, ay, az).all();
    }

    // ---- plumbing ----

    private void log(String s) {
        System.out.println("VISUDO-ARMY2 " + s);
    }

    private void phase(String name, Body body) {
        try {
            body.run();
            results.add(name + "=ok");
            log(name + " OK");
        } catch (Throwable t) {
            String m = t.getClass().getSimpleName() + ": " + t.getMessage();
            if (m.length() > 260) m = m.substring(0, 260);
            results.add(name + "=FAIL(" + m + ")");
            log(name + " FAIL " + m);
        }
        cmd.accept("kill @e[type=!minecraft:player]");
    }

    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    @SuppressWarnings("unchecked")
    private <T> T client(Function<Minecraft, T> f) {
        Object[] out = new Object[1];
        context.runOnClient(c -> out[0] = f.apply(c));
        return (T) out[0];
    }

    /** Polls on the client thread every 10 ticks; returns the ticks it took or -1 when the time ran out. */
    private int until(int max, BooleanSupplier cond) {
        for (int t = 0; t <= max; t += 10) {
            boolean ok = client(c -> cond.getAsBoolean());
            if (ok) return t;
            context.waitTicks(10);
        }
        return -1;
    }

    private void submit(String json) {
        String[] err = new String[1];
        context.runOnClient(c -> {
            try {
                ArmyHub.submit(JsonParser.parseString(json).getAsJsonObject());
            } catch (RuntimeException e) {
                err[0] = e.getMessage();
            }
        });
        if (err[0] != null) throw new AssertionError("command refused: " + err[0] + " <- " + json);
    }

    private void armyOn(boolean on) {
        context.runOnClient(c -> {
            Module m = Modules.get("army");
            if (m == null) throw new AssertionError("army module missing");
            boolean ok = Modules.setEnabled(m, on);
            if (on && !ok) throw new AssertionError("army module did not turn on");
        });
    }

    private void summon(String type, double x, double z, boolean noAi) {
        cmd.accept(String.format(Locale.ROOT, "summon minecraft:%s %.1f %d %.1f {%sPersistenceRequired:1b}", type, x, ay, z, noAi ? "NoAI:1b," : ""));
    }

    private void tp(double x, double z) {
        cmd.accept(String.format(Locale.ROOT, "tp %s %.1f %d %.1f", me, x, ay, z));
    }

    private static List<String[]> rows() {
        List<String[]> out = new ArrayList<>();
        for (String line : ArmyHub.debugUnits()) {
            String[] f = line.split(",");
            if (f.length >= 10) out.add(f);
        }
        return out;
    }

    private static int count(String role) {
        int n = 0;
        for (String[] f : rows()) if ((role == null || f[1].equals(role)) && f[6].equals("true")) n++;
        return n;
    }

    private static int near(String role, double x, double z, double tol) {
        int n = 0;
        for (String[] f : rows()) {
            if ((role != null && !f[1].equals(role)) || !f[6].equals("true")) continue;
            if (Math.hypot(Double.parseDouble(f[2]) - x, Double.parseDouble(f[4]) - z) <= tol) n++;
        }
        return n;
    }

    private static int tab(Minecraft c) {
        int n = 0;
        for (net.minecraft.client.multiplayer.PlayerInfo pi : c.getConnection().getOnlinePlayers()) if (pi.getProfile().name().startsWith("UFQ_")) n++;
        return n;
    }

    private boolean inTab(Minecraft c, String name) {
        for (net.minecraft.client.multiplayer.PlayerInfo pi : c.getConnection().getOnlinePlayers()) if (pi.getProfile().name().equals(name)) return true;
        return false;
    }

    /** Living things of a type around a spot (client thread). */
    private int alive(EntityType<?> type, double x, double z, double r) {
        Minecraft c = Minecraft.getInstance();
        int n = 0;
        AABB box = new AABB(x - r, ay - 4, z - r, x + r, ay + 8, z + r);
        for (Entity e : c.level.getEntities(c.player, box)) if (e.getType() == type && e.isAlive()) n++;
        return n;
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private JsonObject state() throws IOException {
        int[] code = new int[1];
        String body = http("http://127.0.0.1:" + ArmyHub.webPort() + "/api/state", ArmyHub.webToken(), code);
        if (code[0] != 200) throw new IOException("GET /api/state answered " + code[0]);
        return JsonParser.parseString(body).getAsJsonObject();
    }

    private static String http(String url, String key, int[] status) throws IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(4000);
        c.setReadTimeout(8000);
        if (key != null) c.setRequestProperty("X-Token", key);
        status[0] = c.getResponseCode();
        java.io.InputStream in = status[0] >= 400 ? c.getErrorStream() : c.getInputStream();
        return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private String missionStatus(String title) throws IOException {
        String found = "none";
        for (JsonElement m : state().getAsJsonArray("missions")) {
            JsonObject o = m.getAsJsonObject();
            if (o.get("title").getAsString().equals(title)) found = o.get("status").getAsString();
        }
        return found;
    }

    private int selectedCount() throws IOException {
        return state().getAsJsonArray("selected").size();
    }

    /** Turns the owner's view (client side) towards a point. */
    private void lookAt(double x, double y, double z) {
        context.runOnClient(c -> {
            Vec3 eye = c.player.getEyePosition();
            double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
            c.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            c.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        });
        context.waitTicks(3);
    }

    private void rightClick() {
        context.getInput().pressMouse(1);
        context.waitTicks(10);
    }

    // ---- the group ----

    private void all() {
        cmd.accept("kill @e[type=!minecraft:player]");
        me = client(c -> c.player.getName().getString());
        cmd.accept("difficulty normal");
        cmd.accept("clear " + me);
        cmd.accept("give " + me + " minecraft:stone 128");
        cmd.accept("give " + me + " minecraft:cobblestone 64");
        cmd.accept("give " + me + " minecraft:oak_planks 64");
        cmd.accept("effect give " + me + " minecraft:resistance 3000 4 true");
        tp(ax + 0.5, az + 0.5);
        cmd.accept("fill " + (ax - 12) + " " + ay + " " + (az - 12) + " " + (ax + 20) + " " + (ay + 5) + " " + (az + 12) + " minecraft:air");
        context.waitTicks(20);
        armyOn(true);
        context.waitTicks(20);

        phase("archer", this::archer);
        phase("walkingMob", this::walkingMob);
        phase("follow", this::follow);
        phase("guard", this::guard);
        phase("patrol", this::patrol);
        phase("death", this::death);
        phase("offOn", this::offOn);
        phase("house", this::house);
        phase("assault", this::assault);
        phase("guardPost", this::guardPost);
        phase("wand", this::wand);
        phase("sleep", this::sleep);

        String summary = String.join(" | ", results);
        System.out.println("VISUDO-ARMY2 SUMMARY " + summary);
        context.takeScreenshot("23-army-group2");
        submit0("{\"type\":\"disband\",\"units\":\"all\"}");
        context.waitTicks(30);
        armyOn(false);
        context.waitTicks(20);
        cmd.accept("effect clear " + me);
        // group 16: units that play survival by themselves (own file)
        String survival = SurvivalGroup.run(context, cmd, ax, ay, az);
        // group 17: crossing obstacles, mace smash, weapons, the player's mace-pvp module (own file)
        String combat = CombatGroup.run(context, cmd, ax, ay, az);
        if (summary.contains("=FAIL") || survival.contains("=FAIL") || combat.contains("=FAIL")) {
            throw new AssertionError("army group 2: " + summary + " || survival: " + survival + " || combat: " + combat);
        }
    }

    private void submit0(String json) {
        try {
            submit(json);
        } catch (RuntimeException | AssertionError e) {
            log("cleanup refused: " + e.getMessage());
        }
    }

    /** Two archers shoot a husk that stands still 6 to 15 blocks away. Nobody but archers exists, so only a bow can kill it. */
    private void archer() {
        submit("{\"type\":\"spawn\",\"role\":\"archer\",\"count\":2}");
        context.waitTicks(40);
        expect(count("archer") == 2, "archers did not join: " + ArmyHub.debugUnits());
        summon("husk", ax + 15.5, az + 0.5, true);
        context.waitTicks(5);
        int before = client(c -> alive(EntityType.HUSK, ax + 15.5, az + 0.5, 5));
        submit("{\"type\":\"order\",\"kind\":\"attack_move\",\"units\":\"role:archer\",\"at\":[" + (ax + 9.5) + "," + (az + 0.5) + "]}");
        int t = until(700, () -> alive(EntityType.HUSK, ax + 15.5, az + 0.5, 8) == 0);
        context.takeScreenshot("24-army-archers");
        log("archer huskBefore=" + before + " killedAfterTicks=" + t + " archersAlive=" + count("archer"));
        expect(before == 1, "the husk was not there to begin with");
        expect(t >= 0, "the archers did not kill the husk: " + ArmyHub.debugUnits());
        expect(count("archer") == 2, "an archer died");
    }

    /** A husk with AI walks towards the players; two soldiers (and the archers) must kill it and survive. */
    private void walkingMob() {
        submit("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":2}");
        context.waitTicks(40);
        expect(count("soldier") == 2, "soldiers did not join: " + ArmyHub.debugUnits());
        summon("husk", ax - 11.5, az + 0.5, false);
        context.waitTicks(5);
        int before = client(c -> alive(EntityType.HUSK, ax, az, 40));
        int t = until(900, () -> alive(EntityType.HUSK, ax, az, 60) == 0);
        log("walkingMob huskBefore=" + before + " killedAfterTicks=" + t + " alive=" + count(null));
        expect(before == 1, "the husk was not there to begin with");
        expect(t >= 0, "the husk was not killed: " + ArmyHub.debugUnits());
        expect(count(null) == 4, "a unit died in the fight: " + ArmyHub.debugUnits());
    }

    /** The units are sent 16 blocks west, the owner is teleported 20 blocks east of the middle: everybody must come all the way over. */
    private void follow() {
        double wx = ax - 9.5, wz = az + 0.5;
        submit("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[" + wx + "," + wz + "]}");
        int t0 = until(900, () -> near(null, wx, wz, 6.0) == 4);
        expect(t0 >= 0, "the units did not gather in the west first: " + ArmyHub.debugUnits());
        tp(ax + 19.5, az + 0.5);
        context.waitTicks(15); // the client must see the teleport before anything is measured
        double far0 = client(c -> farthest(c));
        submit("{\"type\":\"order\",\"kind\":\"follow\",\"units\":\"all\"}");
        int t = until(1500, () -> farthest(Minecraft.getInstance()) <= 7.0);
        double far1 = client(c -> farthest(c));
        log("follow gatherTicks=" + t0 + " farthestBefore=" + fmt(far0) + " followTicks=" + t + " farthestAfter=" + fmt(far1));
        expect(far0 > 20, "the test did not start with the units far away: " + fmt(far0));
        expect(t >= 0, "the units did not follow the owner: " + ArmyHub.debugUnits());
        expect(count(null) == 4, "a unit was lost on the way: " + ArmyHub.debugUnits());
    }

    /** The greatest distance between the owner (client side) and a living unit. */
    private static double farthest(Minecraft c) {
        double worst = 0;
        for (String[] f : rows()) {
            if (!f[6].equals("true")) continue;
            worst = Math.max(worst, Math.hypot(Double.parseDouble(f[2]) - c.player.getX(), Double.parseDouble(f[4]) - c.player.getZ()));
        }
        return worst;
    }

    /** Soldiers hold a post; a husk that stands inside the radius must die, and they are back at the post afterwards. */
    private void guard() {
        double gx = ax + 10.5, gz = az - 8.5;
        // the archers go far away so only the soldiers can be the ones who fight here
        submit("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"role:archer\",\"at\":[" + (ax - 10.5) + "," + (az + 0.5) + "]}");
        summon("husk", gx + 4, gz, true);
        context.waitTicks(5);
        int before = client(c -> alive(EntityType.HUSK, gx + 4, gz, 6));
        submit("{\"type\":\"order\",\"kind\":\"guard\",\"units\":\"role:soldier\",\"at\":[" + gx + "," + gz + "],\"radius\":8}");
        int t = until(1100, () -> alive(EntityType.HUSK, gx + 4, gz, 6) == 0);
        int t2 = until(400, () -> near("soldier", gx, gz, 5.5) == 2);
        log("guard huskBefore=" + before + " killedAfter=" + t + " backAtPostAfter=" + t2);
        expect(before == 1, "the husk was not there to begin with");
        expect(t >= 0, "the guards did not kill the husk in their post");
        expect(t2 >= 0, "the guards are not at their post: " + ArmyHub.debugUnits());
    }

    /** Two soldiers walk between two points; each must have stood at both. */
    private void patrol() {
        double p1x = ax + 4.5, p1z = az + 8.5, p2x = ax + 12.5, p2z = az + 8.5;
        submit("{\"type\":\"order\",\"kind\":\"patrol\",\"units\":\"role:soldier\",\"points\":[[" + p1x + "," + p1z + "],[" + p2x + "," + p2z + "]]}");
        Map<String, Integer> mask = new HashMap<>();
        int t = until(1100, () -> {
            for (String[] f : rows()) {
                if (!f[1].equals("soldier")) continue;
                double x = Double.parseDouble(f[2]), z = Double.parseDouble(f[4]);
                int m = mask.getOrDefault(f[0], 0);
                if (Math.hypot(x - p1x, z - p1z) <= 3) m |= 1;
                if (Math.hypot(x - p2x, z - p2z) <= 3) m |= 2;
                mask.put(f[0], m);
            }
            if (mask.size() != 2) return false;
            for (int m : mask.values()) if (m != 3) return false;
            return true;
        });
        log("patrol ticks=" + t + " masks=" + mask);
        submit("{\"type\":\"order\",\"kind\":\"stop\",\"units\":\"all\"}");
        expect(t >= 0, "the patrol did not visit both points: " + mask);
    }

    /** An archer is killed: after a short while it must be gone from the game, the tab list and the army, and not come back. */
    private void death() {
        String victim = null;
        for (String[] f : rows()) if (f[1].equals("archer")) victim = f[9];
        expect(victim != null, "no archer to kill");
        String name = victim;
        int before = ArmyHub.unitCount();
        int tabBefore = client(ArmyGroup2::tab);
        cmd.accept("kill " + name);
        int t = until(200, () -> ArmyHub.unitCount() == before - 1 && tab(Minecraft.getInstance()) == tabBefore - 1 && !inTab(Minecraft.getInstance(), name));
        context.waitTicks(60);
        int after = ArmyHub.unitCount();
        int tabAfter = client(ArmyGroup2::tab);
        log("death victim=" + name + " units " + before + "->" + after + " tab " + tabBefore + "->" + tabAfter + " ticks=" + t);
        expect(t >= 0, "the dead bot was not removed: units=" + ArmyHub.unitCount() + " " + ArmyHub.debugUnits());
        expect(after == before - 1 && tabAfter == tabBefore - 1, "the dead bot came back or others vanished: " + ArmyHub.debugUnits());
    }

    /** The module is turned off with units alive: they leave the game; turned on again they come back near where they were. */
    private void offOn() {
        int n = count(null);
        Map<String, double[]> was = new HashMap<>();
        for (String[] f : rows()) was.put(f[0], new double[] {Double.parseDouble(f[2]), Double.parseDouble(f[4])});
        int soldiers = count("soldier"), archers = count("archer");
        armyOn(false);
        context.waitTicks(40);
        int tabOff = client(ArmyGroup2::tab);
        boolean running = ArmyHub.isRunning();
        armyOn(true);
        int t = until(500, () -> count(null) == n && tab(Minecraft.getInstance()) == n);
        double worst = 0;
        for (String[] f : rows()) {
            double[] p = was.get(f[0]);
            if (p == null) {
                worst = 999;
                continue;
            }
            worst = Math.max(worst, Math.hypot(Double.parseDouble(f[2]) - p[0], Double.parseDouble(f[4]) - p[1]));
        }
        log("offOn units=" + n + " tabWhileOff=" + tabOff + " running=" + running + " rejoinTicks=" + t + " worstShift=" + fmt(worst)
            + " soldiers=" + count("soldier") + " archers=" + count("archer") + " web=" + ArmyHub.webPort());
        expect(!running && tabOff == 0, "the bots did not leave when the module went off: running=" + running + " tab=" + tabOff);
        expect(t >= 0, "the units did not come back: " + ArmyHub.debugUnits());
        expect(count("soldier") == soldiers && count("archer") == archers, "roles changed: " + ArmyHub.debugUnits());
        expect(worst <= 6, "the units came back too far from where they were: " + fmt(worst));
        expect(ArmyHub.webPort() > 0, "the web console did not come back");
    }

    /** Two workers build a small house: stone floor, cobblestone walls, planks roof. */
    private void house() throws IOException {
        tp(ax + 0.5, az + 0.5);
        submit("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":2}");
        context.waitTicks(40);
        int x1 = ax - 10, z1 = az - 6;
        submit("{\"type\":\"mission\",\"preset\":\"house\",\"box\":[" + x1 + "," + ay + "," + z1 + "," + (x1 + 2) + "," + (ay + 2) + "," + (z1 + 2)
            + "],\"wall\":\"cobblestone\",\"floor\":\"stone\",\"roof\":\"oak_planks\",\"workers\":2}");
        int t = until(3000, () -> houseBlocks(x1, z1)[3] == 26);
        int[] b = client(c -> houseBlocks(x1, z1));
        String status = missionStatus("Uy qurish");
        log("house ticks=" + t + " floor=" + b[0] + "/9 walls=" + b[1] + "/8 roof=" + b[2] + "/9 mission=" + status);
        context.takeScreenshot("25-army-house");
        if (t < 0) log("house units=" + ArmyHub.debugUnits());
        expect(t >= 0, "the house is not finished: floor=" + b[0] + " walls=" + b[1] + " roof=" + b[2]);
        // the mission is reported as finished by the scheduler a moment later
        for (int i = 0; i < 10 && !status.equals("done"); i++) {
            context.waitTicks(20);
            status = missionStatus("Uy qurish");
        }
        expect(status.equals("done"), "the house mission is " + status);
    }

    /** {floor stones, wall cobblestones, roof planks, total}. */
    private int[] houseBlocks(int x1, int z1) {
        Minecraft c = Minecraft.getInstance();
        int floor = 0, walls = 0, roof = 0;
        for (int dx = 0; dx < 3; dx++) {
            for (int dz = 0; dz < 3; dz++) {
                if (is(c, x1 + dx, ay, z1 + dz, Blocks.STONE)) floor++;
                if (is(c, x1 + dx, ay + 2, z1 + dz, Blocks.OAK_PLANKS)) roof++;
                boolean ring = !(dx == 1 && dz == 1);
                if (ring && is(c, x1 + dx, ay + 1, z1 + dz, Blocks.COBBLESTONE)) walls++;
            }
        }
        return new int[] {floor, walls, roof, floor + walls + roof};
    }

    private static boolean is(Minecraft c, int x, int y, int z, Block b) {
        return c.level.getBlockState(new BlockPos(x, y, z)).is(b);
    }

    /** The assault preset: soldiers and an archer attack-move to a spot where two husks stand still. */
    private void assault() throws IOException {
        submit("{\"type\":\"order\",\"kind\":\"stop\",\"units\":\"all\"}");
        context.waitTicks(20);
        double tx = ax + 13.5, tz = az - 2.5;
        summon("husk", tx + 3, tz, true);
        summon("husk", tx, tz - 4, true);
        context.waitTicks(5);
        int before = client(c -> alive(EntityType.HUSK, tx, tz, 10));
        submit("{\"type\":\"mission\",\"preset\":\"assault\",\"at\":[" + tx + "," + tz + "],\"soldiers\":2,\"archers\":1}");
        int t = until(1500, () -> alive(EntityType.HUSK, tx, tz, 12) == 0);
        int t2 = until(600, () -> near(null, tx, tz, 8) >= 3);
        String status = "";
        for (int i = 0; i < 10; i++) {
            status = missionStatus("Hujum");
            if (status.equals("done")) break;
            context.waitTicks(20);
        }
        log("assault huskBefore=" + before + " killedAfter=" + t + " arrivedAfter=" + t2 + " mission=" + status + " alive=" + count(null));
        expect(before == 2, "the two husks were not there to begin with");
        expect(t >= 0, "the assault did not kill the husks: " + ArmyHub.debugUnits());
        expect(status.equals("done"), "the assault mission is " + status);
        expect(count("soldier") == 2 && count("archer") == 1, "a unit died in the assault: " + ArmyHub.debugUnits());
    }

    /** The guard-post preset: two soldiers hold a spot for the shortest time the preset allows, then the mission is done. */
    private void guardPost() throws IOException {
        submit("{\"type\":\"order\",\"kind\":\"stop\",\"units\":\"all\"}");
        context.waitTicks(20);
        double gx = ax + 8.5, gz = az + 4.5;
        submit("{\"type\":\"mission\",\"preset\":\"guard\",\"at\":[" + gx + "," + gz + "],\"radius\":6,\"seconds\":5,\"soldiers\":2,\"archers\":0}");
        String status = "";
        int t = -1;
        for (int i = 0; i < 40; i++) {
            status = missionStatus("Qo'riqlash posti");
            if (status.equals("done")) {
                t = i * 20;
                break;
            }
            context.waitTicks(20);
        }
        log("guardPost ticks=" + t + " mission=" + status + " units=" + ArmyHub.debugUnits());
        expect(t >= 0, "the guard-post mission is " + status);
    }

    /** The wand: right-click at the air selects everybody, at a unit toggles it, at the ground sends the selected units there. */
    private void wand() throws IOException {
        submit("{\"type\":\"order\",\"kind\":\"stop\",\"units\":\"all\"}");
        tp(ax + 0.5, az + 0.5);
        cmd.accept("give " + me + " minecraft:stick 1");
        context.waitTicks(15);
        int slot = client(c -> {
            int s = -1;
            for (int i = 0; i < 9; i++) if (c.player.getInventory().getItem(i).is(Items.STICK)) s = i;
            if (s >= 0) c.player.getInventory().setSelectedSlot(s);
            return s;
        });
        expect(slot >= 0, "the stick did not arrive in the hotbar");
        int units = count(null);
        submit("{\"type\":\"select\",\"mode\":\"clear\",\"units\":\"all\"}");
        context.waitTicks(10);
        int s0 = selectedCount();
        boolean screenFree = client(c -> c.screen == null);

        // 1) the air: select everybody
        context.runOnClient(c -> {
            c.player.setYRot(0f);
            c.player.setXRot(-50f);
        });
        context.waitTicks(3);
        rightClick();
        int s1 = selectedCount();

        // 2) a unit: toggle it (aim at the first one that is alive)
        double[] target = client(c -> {
            for (String[] f : rows()) {
                if (f[6].equals("true")) return new double[] {Double.parseDouble(f[2]), Double.parseDouble(f[3]) + 0.9, Double.parseDouble(f[4])};
            }
            return null;
        });
        expect(target != null, "no unit to aim at");
        context.runOnClient(c -> {
            Vec3 eye = c.player.getEyePosition();
            double dx = target[0] - eye.x, dy = target[1] - eye.y, dz = target[2] - eye.z;
            c.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            c.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
        });
        context.waitTicks(3);
        rightClick();
        int s2 = selectedCount();

        // 3) the air again: everybody; then the ground 9 blocks north: they all walk there
        context.runOnClient(c -> {
            c.player.setYRot(0f);
            c.player.setXRot(-50f);
        });
        context.waitTicks(3);
        rightClick();
        int s3 = selectedCount();
        double tx = ax + 0.5, tz = az + 0.5 - 9.19;
        context.runOnClient(c -> {
            c.player.setYRot(180f);
            c.player.setXRot(10f);
        });
        context.waitTicks(3);
        rightClick();
        int t = until(900, () -> near(null, tx, tz, 5.5) == units);
        log("wand slot=" + slot + " screenFree=" + screenFree + " units=" + units + " selected clear=" + s0 + " air=" + s1 + " unitClick=" + s2 + " airAgain=" + s3
            + " walkTicks=" + t + " near=" + client(c -> near(null, tx, tz, 5.5)));
        context.takeScreenshot("26-army-wand");
        expect(screenFree, "a screen is open, the wand cannot work");
        expect(s0 == 0, "the selection was not cleared: " + s0);
        expect(s1 == units, "the air click selected " + s1 + " of " + units);
        expect(s2 == units - 1, "the click on a unit left " + s2 + " selected, expected " + (units - 1));
        expect(s3 == units, "the second air click selected " + s3 + " of " + units);
        expect(t >= 0, "the ground click did not send the units: " + ArmyHub.debugUnits());
    }
    /** The owner goes to bed at night: the units must not stop the game from skipping the night. */
    private void sleep() {
        int bx = ax + 2;
        cmd.accept("time set 13000");
        cmd.accept("gamerule advance_time true"); // the test world has time frozen; the night skip needs it running
        cmd.accept("gamerule players_sleeping_percentage");
        cmd.accept("kill @e[type=!minecraft:player]");
        cmd.accept("setblock " + bx + " " + ay + " " + az + " minecraft:red_bed[facing=east,part=foot]");
        cmd.accept("setblock " + (bx + 1) + " " + ay + " " + az + " minecraft:red_bed[facing=east,part=head]");
        tp(ax + 0.5, az + 0.5);
        context.runOnClient(c -> c.player.getInventory().setSelectedSlot(8)); // an empty hand: the wand must not take the click
        context.waitTicks(15);
        int units = count(null);
        lookAt(bx + 0.5, ay + 0.5, az + 0.5);
        rightClick();
        context.waitTicks(20);
        boolean inBed = client(c -> c.player.isSleeping());
        int t = until(500, () -> !Minecraft.getInstance().player.isSleeping());
        cmd.accept("time set day");
        cmd.accept("gamerule advance_time false");
        log("sleep units=" + units + " ownerInBed=" + inBed + " awakeAfterTicks=" + t);
        expect(inBed, "the owner did not get into the bed");
        expect(t >= 0, "the night was not skipped: the owner is still in bed after 500 ticks");
    }
}
