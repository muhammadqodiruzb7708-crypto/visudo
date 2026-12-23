package dev.visudo.test;

import com.google.gson.JsonParser;
import dev.visudo.client.army.Arsenal;
import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.modules.MacePvpModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * Group 17: moving and fighting. A soldier is sent across a course that a plain walk cannot cross (a long dirt wall, a
 * stream, a ridge of stone steps, a plank wall with a closed door); soldiers fall onto a zombie with a mace, and fight a
 * zombie with sword, axe and spear in the bag; the player's own mace-pvp module drops onto a zombie. Every part is a phase:
 * a failure is recorded and the next phase still runs.
 */
@SuppressWarnings("UnstableApiUsage")
final class CombatGroup {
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

    private CombatGroup(ClientGameTestContext context, Consumer<String> cmd, int ax, int ay, int az) {
        this.context = context;
        this.cmd = cmd;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
    }

    static String run(ClientGameTestContext context, Consumer<String> cmd, int ax, int ay, int az) {
        return new CombatGroup(context, cmd, ax, ay, az).all();
    }

    // ---- plumbing ----

    private void log(String s) {
        System.out.println("VISUDO-COMBAT " + s);
    }

    private void phase(String name, Body body) {
        try {
            body.run();
            results.add(name + "=ok");
            log(name + " OK");
        } catch (Throwable t) {
            String m = t.getClass().getSimpleName() + ": " + t.getMessage();
            if (m.length() > 300) m = m.substring(0, 300);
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

    private void tp(double x, double y, double z) {
        cmd.accept(String.format(Locale.ROOT, "tp %s %.1f %.1f %.1f", me, x, y, z));
    }

    /** Fields of the first unit: id, role, x, y, z, order, alive, label, work, name. */
    private static String[] unit() {
        for (String line : ArmyHub.debugUnits()) {
            String[] f = line.split(",");
            if (f.length >= 10) return f;
        }
        return null;
    }

    private static double[] pos(String[] f) {
        return new double[] {Double.parseDouble(f[2]), Double.parseDouble(f[3]), Double.parseDouble(f[4])};
    }

    private static int zombiesNear(double x, double y, double z, double r) {
        Minecraft c = Minecraft.getInstance();
        int n = 0;
        for (Entity e : c.level.getEntities((Entity) null, new AABB(x - r, y - r, z - r, x + r, y + r, z + r), en -> en.getType() == EntityType.ZOMBIE)) {
            if (e instanceof LivingEntity le && le.isAlive()) n++;
        }
        return n;
    }

    /** Exactly one soldier, new, next to the owner; the name of its game profile. */
    private String spawnSoldier() {
        submit("{\"type\":\"disband\",\"units\":\"all\"}");
        context.waitTicks(30);
        submit("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":1}");
        context.waitTicks(40);
        String[] u = client(c -> unit());
        expect(u != null, "the soldier did not join: " + ArmyHub.debugUnits());
        return u[9];
    }

    private void zombie(double x, double z, String nbt) {
        cmd.accept("difficulty easy"); // monsters cannot be summoned in peaceful; the nav phase ran peaceful on purpose
        cmd.accept(String.format(Locale.ROOT, "summon minecraft:zombie %.1f %d %.1f {NoAI:1b,PersistenceRequired:1b%s}", x, ay, z, nbt));
    }

    // ---- the group ----

    private String all() {
        me = client(c -> c.player.getName().getString());
        cmd.accept("kill @e[type=!minecraft:player]");
        cmd.accept("difficulty peaceful");
        cmd.accept("effect give " + me + " minecraft:resistance 3000 4 true");
        cmd.accept("clear " + me);
        context.waitTicks(10);
        armyOn(true);
        context.waitTicks(20);

        phase("nav", this::nav);
        phase("smash", this::smash);
        phase("weapons", this::weapons);
        phase("macePvp", this::macePvp);

        String summary = String.join(" | ", results);
        System.out.println("VISUDO-COMBAT SUMMARY " + summary);
        try {
            submit("{\"type\":\"disband\",\"units\":\"all\"}");
        } catch (RuntimeException | AssertionError e) {
            log("cleanup refused: " + e.getMessage());
        }
        context.waitTicks(30);
        armyOn(false);
        context.waitTicks(10);
        cmd.accept("effect clear " + me);
        cmd.accept("difficulty normal");
        return summary;
    }

    /** One soldier crosses a dirt wall (too long to go round), a stream, a stone ridge and a plank wall with a closed door. */
    private void nav() {
        int zl = az - 40, zr = az + 40;
        tp(ax + 2.5, ay, az + 0.5);
        context.waitTicks(30);
        String name = spawnSoldier();
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air", ax - 30, ay, zl, ax + 1, ay + 4, zr));
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:dirt", ax - 6, ay, zl, ax - 6, ay + 1, zr)); // wall
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:water", ax - 11, ay - 1, zl, ax - 11, ay - 1, zr)); // stream, one deep
        int[] heights = {1, 2, 3, 2, 1};
        for (int i = 0; i < heights.length; i++) { // ridge of steps
            cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:stone", ax - 14 - i, ay, zl, ax - 14 - i, ay + heights[i] - 1, zr));
        }
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:oak_planks", ax - 22, ay, zl, ax - 22, ay + 3, zr));
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air", ax - 22, ay, az, ax - 22, ay + 1, az));
        cmd.accept(String.format(Locale.ROOT, "setblock %d %d %d minecraft:oak_door[facing=east,half=lower,hinge=left,open=false]", ax - 22, ay, az));
        cmd.accept(String.format(Locale.ROOT, "setblock %d %d %d minecraft:oak_door[facing=east,half=upper,hinge=left,open=false]", ax - 22, ay + 1, az));
        cmd.accept(String.format(Locale.ROOT, "tp %s %.1f %d %.1f", name, ax + 0.5, ay, az + 0.5));
        context.waitTicks(20);
        double gx = ax - 27.5, gz = az + 0.5;
        submit("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[" + gx + "," + gz + "]}");
        int t = -1;
        for (int i = 0; i <= 2400; i += 50) {
            context.waitTicks(50);
            String[] u = client(c -> unit());
            if (u == null) continue;
            double[] p = pos(u);
            double d = Math.hypot(p[0] - gx, p[2] - gz);
            if (i % 200 == 0) log("nav t=" + i + " at " + String.format(Locale.ROOT, "%.1f,%.1f,%.1f", p[0], p[1], p[2]) + " d=" + String.format(Locale.ROOT, "%.1f", d) + " " + u[7] + " " + u[5]);
            if (d <= 3.0) {
                t = i;
                break;
            }
        }
        context.takeScreenshot("29-nav-course");
        String[] u = client(c -> unit());
        log("nav arrived after " + t + " ticks; unit " + (u == null ? "gone" : String.join(",", u)));
        expect(t >= 0, "the soldier did not cross the course: " + (u == null ? "gone" : String.join(",", u)));
    }

    /** A soldier with a mace is dropped from 10 blocks onto a zombie: the smash (the game's fall bonus) kills it. */
    private void smash() {
        double zx = ax + 40.5, zz = az + 0.5;
        tp(zx, ay, zz + 4);
        context.waitTicks(30);
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air", (int) zx - 6, ay, (int) zz - 6, (int) zx + 6, ay + 14, (int) zz + 6));
        String name = spawnSoldier();
        cmd.accept("give " + name + " minecraft:mace");
        context.waitTicks(5);
        zombie(zx, zz, "");
        context.waitTicks(5);
        int before = client(c -> zombiesNear(zx, ay, zz, 4));
        expect(before == 1, "the zombie is not there: " + before);
        int smashesBefore = Arsenal.smashes;
        cmd.accept(String.format(Locale.ROOT, "tp %s %.1f %d %.1f", name, zx, ay + 10, zz));
        int t = until(200, () -> zombiesNear(zx, ay, zz, 6) == 0);
        log("smash zombie dead after " + t + " ticks, smashes " + smashesBefore + "->" + Arsenal.smashes + " hits=" + Arsenal.hits);
        expect(Arsenal.smashes > smashesBefore, "the mace was not used while falling");
        expect(t >= 0, "the zombie survived the smash");
        expect(t <= 120, "the zombie took too long to die (not one smash?): " + t);
    }

    /** With sword, axe and spear in the bag the soldier still kills a zombie on the ground. */
    private void weapons() {
        double zx = ax + 40.5, zz = az + 0.5;
        tp(zx, ay, zz + 4);
        context.waitTicks(20);
        String name = spawnSoldier();
        for (String item : new String[] {"iron_axe", "iron_spear", "iron_sword"}) cmd.accept("give " + name + " minecraft:" + item);
        cmd.accept(String.format(Locale.ROOT, "tp %s %.1f %d %.1f", name, zx - 6, ay, zz));
        context.waitTicks(10);
        zombie(zx, zz, "");
        context.waitTicks(5);
        int hitsBefore = Arsenal.hits;
        int t = until(500, () -> zombiesNear(zx, ay, zz, 8) == 0);
        log("weapons zombie dead after " + t + " ticks, hits " + hitsBefore + "->" + Arsenal.hits);
        expect(t >= 0, "the zombie was not killed");
        expect(Arsenal.hits > hitsBefore, "no hits were counted");
    }

    /** The player's mace-pvp module: falls onto a zombie from 10 blocks and smashes it. */
    private void macePvp() {
        submit("{\"type\":\"disband\",\"units\":\"all\"}");
        context.waitTicks(30);
        double zx = ax + 40.5, zz = az + 0.5;
        tp(zx, ay, zz + 4);
        context.waitTicks(20);
        cmd.accept("clear " + me);
        cmd.accept("give " + me + " minecraft:mace");
        cmd.accept("item replace entity " + me + " hotbar.0 with minecraft:mace");
        tp(zx, ay + 12, zz + 0.2);
        context.waitTicks(2);
        zombie(zx, zz, "");
        context.waitTicks(10);
        Module m = client(c -> Modules.get("mace-pvp"));
        expect(m instanceof MacePvpModule, "mace-pvp module missing");
        context.runOnClient(c -> {
            c.player.getInventory().setSelectedSlot(0);
            Modules.setEnabled(m, true);
        });
        int t = until(240, () -> ((MacePvpModule) m).smashes() > 0);
        log("macePvp smash after " + t + " ticks: hits=" + ((MacePvpModule) m).hits() + " smashes=" + ((MacePvpModule) m).smashes() + " note=" + ((MacePvpModule) m).note());
        context.runOnClient(c -> Modules.setEnabled(m, false));
        expect(t >= 0, "the module made no smash hit: hits=" + ((MacePvpModule) m).hits() + " note=" + ((MacePvpModule) m).note());
    }
}
