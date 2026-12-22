package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Pathfinder;
import dev.visudo.core.Pathfinder.Node;
import dev.visudo.core.Trips;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Walks to a place by itself: plans a route over the blocks (A*), then turns the player and holds the movement keys
 * the way a person would. It presses keys only, so it needs the same room to move you do: it does not break or place
 * blocks, open doors, swim or climb ladders. Start it with {@code /visudo goto x y z} (or from a waypoint); stop it
 * with {@code /visudo stop} or by switching the module off.
 */
public final class AutopilotModule extends Module {
    public static final int ANY_LEVEL = Integer.MIN_VALUE;
    private static final Trips TRIPS = new Trips();
    private static final long SEARCH_NANOS = 4_000_000L; // search time per tick
    private static String outcome = "idle", reason = "";
    private static int lastReplans;

    private final BoolSetting sprint = add(new BoolSetting("sprint", "Yo'lda yugurib boradi.", true));
    private final IntSetting turn = add(new IntSetting("turn", "Bir tikda eng ko'pi bilan necha gradus buriladi.", 25, 5, 90));
    private final IntSetting search = add(new IntSetting("search", "Yo'l qidirishda ko'rib chiqiladigan eng ko'p katak.", 8000, 1000, 30000));
    private final IntSetting timeout = add(new IntSetting("timeout", "Eng ko'pi bilan necha soniya yuradi (0 = cheklovsiz).", 180, 0, 900));
    private final IntSetting maxFall = add(new IntSetting("max-fall", "Eng ko'pi bilan necha blok pastga sakraydi.", 3, 1, 3));
    private final BoolSetting jump = add(new BoolSetting("jump", "Sakrab chiqishga ruxsat.", true));
    private final IntSetting minHealth = add(new IntSetting("min-health", "Jon shuncha qolsa to'xtaydi (0 = o'chiq).", 6, 0, 19));
    private final BoolSetting sound = add(new BoolSetting("sound", "Yetib borganda ovoz beradi.", true));

    private ClientLevel level;
    private boolean hasGoal, paused, complete, announced, turned;
    private int goalX, goalY, goalZ;
    private List<Node> path;
    private Pathfinder.Search pending;
    private final Map<Node, Integer> deadEnds = new HashMap<>();
    private int idx, ticks, plannedAt, airTicks, noPath, stuck, plans, retryAt;
    private double lastX, lastZ, prevX, prevZ, walked, initial;

    public AutopilotModule() {
        super("autopilot", "Belgilangan joyga o'zi yo'l topib yuradi (/visudo goto x y z).", Category.AUTOPILOT);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    /** "running", "arrived", "failed", "stopped" or "idle": how the last trip ended. */
    public static String lastOutcome() {
        return outcome;
    }

    /** How many times the last leg was planned again after its first plan. */
    public static int lastReplans() {
        return lastReplans;
    }

    public static Trips trips() {
        return TRIPS;
    }

    public static boolean active() {
        return Modules.get("autopilot") instanceof AutopilotModule m && m.isEnabled() && m.hasGoal;
    }

    /** Starts (or redirects) a trip. {@code y} may be {@link #ANY_LEVEL}. False when there is no world or the module failed. */
    public static boolean goTo(int x, int y, int z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        if (!(Modules.get("autopilot") instanceof AutopilotModule m)) return false;
        if (!m.isEnabled() && !Modules.setEnabled(m, true)) return false;
        TRIPS.clear();
        TRIPS.started(new Trips.Goal(x, y, z), new Trips.Goal(mc.player.getBlockX(), feet(mc.player), mc.player.getBlockZ()));
        m.paused = false;
        m.setGoal(x, y, z);
        m.warnings(mc);
        return true;
    }

    /** Adds a point after the current one, or starts a trip there when none is running. */
    public static boolean queue(int x, int y, int z) {
        if (!active()) return goTo(x, y, z);
        TRIPS.add(new Trips.Goal(x, y, z));
        return true;
    }

    public static void stop() {
        if (Modules.get("autopilot") instanceof AutopilotModule m && m.isEnabled()) Modules.setEnabled(m, false);
    }

    /** Pauses or resumes the running trip. False when nothing is running. */
    public static boolean setPaused(boolean value) {
        if (!active() || !(Modules.get("autopilot") instanceof AutopilotModule m)) return false;
        m.paused = value;
        m.path = null;
        m.pending = null;
        release(Minecraft.getInstance());
        return true;
    }

    public static String show(Trips.Goal g) {
        return g.x() + " " + (g.y() == ANY_LEVEL ? "~" : String.valueOf(g.y())) + " " + g.z();
    }

    public static List<String> status() {
        List<String> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || !(Modules.get("autopilot") instanceof AutopilotModule m)) {
            out.add("autopilot yurmayapti. Oxirgi holat: " + (reason.isEmpty() ? "yo'q" : reason));
            return out;
        }
        double left = m.left(mc.player);
        out.add("nishon: " + show(new Trips.Goal(m.goalX, m.goalY, m.goalZ)) + (m.paused ? " (pauza)" : ""));
        out.add("qoldi " + Math.round(left) + " blok, " + Trips.percent(m.initial, left) + "%, taxminan " + Trips.etaSeconds(left, m.walked, m.ticks) + " s");
        out.add("yurildi " + Math.round(m.walked) + " blok, " + m.ticks / 20 + " s; navbatda " + TRIPS.queued() + (TRIPS.patrolling() ? ", patrul" : ""));
        return out;
    }

    private double left(LocalPlayer p) {
        return Math.hypot(goalX + 0.5 - p.getX(), goalZ + 0.5 - p.getZ());
    }

    private void warnings(Minecraft mc) {
        if (mc.player.getFoodData().getFoodLevel() <= 6) Chat.info("Diqqat: ochlik past, yugura olmaysiz.");
        long time = mc.level.getDayTime() % 24000;
        if (mc.level.dimension() == Level.OVERWORLD && time >= 13000 && time < 23000) Chat.info("Diqqat: hozir tun.");
    }

    private void setGoal(int x, int y, int z) {
        LocalPlayer p = Minecraft.getInstance().player;
        goalX = x;
        goalY = y;
        goalZ = z;
        hasGoal = true;
        path = null;
        pending = null;
        deadEnds.clear();
        idx = 0;
        ticks = plannedAt = airTicks = noPath = stuck = plans = retryAt = lastReplans = 0;
        announced = turned = false;
        walked = 0;
        outcome = "running";
        if (p != null) {
            lastX = prevX = p.getX();
            lastZ = prevZ = p.getZ();
            initial = left(p);
        }
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) throw new IllegalStateException("not in a world");
        level = mc.level;
        hasGoal = false;
        paused = false;
        path = null;
        pending = null;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (outcome.equals("running")) {
            outcome = "stopped";
            reason = "o'zingiz to'xtatdingiz";
        }
        TRIPS.clear();
        hasGoal = false;
        paused = false;
        path = null;
        pending = null;
        level = null;
        if (mc.getWindow() != null) KeyMapping.setAll(); // keys go back to what the hands are really doing
    }

    private void finish(String result, String message) {
        outcome = result;
        reason = message;
        Chat.info(message);
        Modules.setEnabled(this, false);
    }

    private void fail(LocalPlayer p, String message) {
        finish("failed", message + " Nishongacha " + Math.round(left(p)) + " blok qoldi.");
    }

    private static void release(Minecraft mc) {
        var o = mc.options;
        o.keyUp.setDown(false);
        o.keySprint.setDown(false);
        o.keyJump.setDown(false);
    }

    /** The cell the feet are in. On a slab or dirt path the player stands a little below the next block. */
    private static int feet(LocalPlayer p) {
        return Mth.floor(p.getY() + 0.5);
    }

    private Pathfinder.Options options() {
        return new Pathfinder.Options(maxFall.get(), jump.get());
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level != level) {
            finish("failed", "Dunyodan chiqildi, to'xtadim.");
            return;
        }
        if (!hasGoal) {
            finish("failed", "Nishon yo'q. Masalan: /visudo goto 100 64 -20");
            return;
        }
        if (!p.isAlive()) {
            finish("failed", "O'yinchi halok bo'ldi, to'xtadim.");
            return;
        }
        double moved = Math.hypot(p.getX() - prevX, p.getZ() - prevZ);
        prevX = p.getX();
        prevZ = p.getZ();
        if (mc.screen != null || paused) { // a menu or chat is open, or the trip is paused: stand still
            release(mc);
            return;
        }
        if (moved < 2) walked += moved; // a teleport is not walking
        ticks++;
        if (timeout.get() > 0 && ticks > timeout.get() * 20) {
            fail(p, "Vaqt tugadi, to'xtadim.");
            return;
        }
        if (minHealth.get() > 0 && p.getHealth() <= minHealth.get()) {
            fail(p, "Jon kam qoldi, to'xtadim.");
            return;
        }
        if (left(p) < 1.0 && (goalY == ANY_LEVEL || Math.abs(p.getY() - goalY) < 0.75)) {
            arrive(mc, p);
            return;
        }
        if (path != null && (offPath(p) || (ticks % 10 == 0 && p.onGround() && blocked(mc)))) {
            path = null;
            pending = null;
        }
        boolean stale = path != null && !complete && ticks - plannedAt >= 40 && (p.onGround() || p.isInWater()); // never mid-jump
        if (pending == null && (path == null || stale)) startSearch(mc, p);
        if (pending != null && !advance(p)) return;
        if (path == null) {
            release(mc);
            return;
        }
        follow(mc, p);
        watchProgress(p);
    }

    private void arrive(Minecraft mc, LocalPlayer p) {
        if (sound.get()) p.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        Trips.Goal next = TRIPS.arrived(new Trips.Goal(goalX, goalY, goalZ));
        if (next == null) {
            finish("arrived", "Yetib keldim (" + Math.round(walked) + " blok, " + ticks / 20 + " s).");
            return;
        }
        Chat.info("Nuqtaga yetdim, keyingisi: " + show(next));
        release(mc);
        setGoal(next.x(), next.y(), next.z());
    }

    /** True when the player is nowhere near the route any more (pushed, fell, teleported, washed away). */
    private boolean offPath(LocalPlayer p) {
        if (!p.onGround() && !p.isInWater()) return false;
        int from = Math.max(0, idx - 2), to = Math.min(path.size() - 1, idx + 4);
        double best = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) best = Math.min(best, flat(p, path.get(i)));
        return best > 3.5 || (p.onGround() && Math.abs(p.getY() - path.get(Math.min(idx, path.size() - 1)).y()) > 5);
    }

    /** True when something changed on the next few steps, such as a block placed in the way. */
    private boolean blocked(Minecraft mc) {
        WorldTerrain terrain = new WorldTerrain(mc.level);
        Pathfinder.Options opt = options();
        for (int i = Math.max(1, idx + 1); i < Math.min(path.size(), idx + 5); i++) {
            if (!Pathfinder.legalMove(terrain, path.get(i - 1), path.get(i), opt)) return true;
        }
        return false;
    }

    private void startSearch(Minecraft mc, LocalPlayer p) {
        if (ticks < retryAt) return;
        if (!p.onGround() && !p.isInWater() && airTicks++ < 40) return; // let a fall finish first
        airTicks = 0;
        Node start = new Node(p.getBlockX(), feet(p), p.getBlockZ());
        pending = new Pathfinder.Search(new WorldTerrain(mc.level), start, goalX, goalY, goalZ, search.get(), options());
    }

    /** Works on the search for a few milliseconds. False when the trip ended. */
    private boolean advance(LocalPlayer p) {
        long t0 = System.nanoTime();
        boolean done;
        do {
            done = pending.step(100);
        } while (!done && System.nanoTime() - t0 < SEARCH_NANOS);
        if (!done) return true;
        Pathfinder.Result r = pending.result();
        pending = null;
        plannedAt = ticks;
        lastReplans = plans++;
        if (r.path().size() <= 1 && !r.complete()) {
            path = null;
            retryAt = ticks + 20; // give chunks a second to load
            if (++noPath >= 3) {
                fail(p, "Yo'l topilmadi (to'siq bor yoki joy hali yuklanmagan).");
                return false;
            }
            return true;
        }
        noPath = 0;
        path = r.path();
        complete = r.complete();
        idx = nearest(p);
        if (!announced) {
            announced = true;
            Chat.info(complete ? "Yo'l topildi: " + (path.size() - 1) + " qadam." : "Yo'l to'liq topilmadi, eng yaqin joygacha boraman.");
        }
        return true;
    }

    /** The player may have walked on while the search ran: start from the closest of the first steps. */
    private int nearest(LocalPlayer p) {
        int found = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < Math.min(path.size(), 12); i++) {
            double d = flat(p, path.get(i));
            if (Math.abs(path.get(i).y() - feet(p)) <= 1 && d < best) {
                best = d;
                found = i;
            }
        }
        return found;
    }

    private static double flat(LocalPlayer p, Node n) {
        return Math.hypot(n.x() + 0.5 - p.getX(), n.z() + 0.5 - p.getZ());
    }

    private static double surface(ClientLevel level, Node n) {
        BlockPos pos = new BlockPos(n.x(), n.y() - 1, n.z());
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? n.y() : n.y() - 1 + shape.max(Direction.Axis.Y);
    }

    private void follow(Minecraft mc, LocalPlayer p) {
        while (idx < path.size() - 1) {
            Node n = path.get(idx), next = path.get(idx + 1);
            boolean rose = idx > 0 && n.y() > path.get(idx - 1).y();
            boolean reached = flat(p, n) < 0.6 && (!rose || p.getY() >= surface(mc.level, n) - 0.2);
            boolean passed = next.y() == n.y() && feet(p) == n.y() && flat(p, next) < 0.7;
            if (reached || passed) idx++;
            else break;
        }
        Node t = path.get(idx);
        double dx = t.x() + 0.5 - p.getX(), dz = t.z() + 0.5 - p.getZ();
        double flat = Math.hypot(dx, dz);
        if (idx == path.size() - 1 && flat < 0.6 && !complete) { // the closest point was reached: look further
            if (deadEnds.merge(t, 1, Integer::sum) >= 3) {
                fail(p, "Aylanib qoldim, nishonga yo'l yo'q.");
                return;
            }
            path = null;
            release(mc);
            return;
        }
        float left = 0;
        if (flat > 0.05) {
            float want = (float) Math.toDegrees(Math.atan2(-dx, dz)); // yaw 0 looks along +z
            float cur = p.getYRot();
            float diff = Mth.wrapDegrees(want - cur);
            float step = Mth.clamp(diff, -turn.get(), turn.get());
            p.setYRot(cur + step);
            left = Math.abs(diff - step);
        }
        var o = mc.options;
        boolean forward = left < 40;
        if (!forward) turned = true;
        o.keyUp.setDown(forward);
        o.keyDown.setDown(false);
        o.keyLeft.setDown(false);
        o.keyRight.setDown(false);
        o.keySprint.setDown(sprint.get() && forward && left < 12 && p.onGround());
        o.keyJump.setDown(jump.get() && forward && p.onGround() && t.y() > feet(p) && flat < 1.3);
    }

    /** Every 1.5 seconds: if hardly any distance was covered, plan again; after three failures give up. */
    private void watchProgress(LocalPlayer p) {
        if (ticks % 30 != 0 || path == null) return;
        double moved = Math.hypot(p.getX() - lastX, p.getZ() - lastZ);
        lastX = p.getX();
        lastZ = p.getZ();
        boolean wasTurning = turned;
        turned = false;
        if (moved >= 1.0) {
            stuck = 0;
        } else if (moved < 0.3 && !wasTurning && path.size() > 1) {
            path = null;
            pending = null;
            if (++stuck >= 3) fail(p, "Tiqilib qoldim, to'xtadim.");
        }
    }

    /** The loaded world as the pathfinder sees it. One instance per search; looks are cached. */
    private static final class WorldTerrain implements Pathfinder.Terrain {
        private static final int SOLID = 1, AVOID = 2, FLOOR = 4, HARM = 8;
        private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        private final ClientLevel level;
        private final int minY;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final Map<Long, Integer> cache = new HashMap<>();

        WorldTerrain(ClientLevel level) {
            this.level = level;
            this.minY = level.getMinY();
        }

        private static boolean harmful(BlockState s) {
            if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)) return s.getValue(CampfireBlock.LIT);
            return s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POINTED_DRIPSTONE)
                || s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_GATEWAY);
        }

        private int look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            Integer have = cache.get(k);
            if (have != null) return have;
            int v;
            pos.set(x, y, z);
            if (y < minY) {
                v = SOLID; // below the world: a wall, never a floor
            } else if (!level.hasChunkAt(pos)) {
                v = SOLID; // not loaded yet: unknown counts as a wall
            } else {
                BlockState s = level.getBlockState(pos);
                VoxelShape shape = s.getCollisionShape(level, pos);
                double top = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
                boolean harm = s.getFluidState().is(FluidTags.LAVA) || harmful(s);
                boolean solid = !shape.isEmpty() && (top > 0.25 || harm); // carpet and thin snow are walked over
                boolean avoid = !s.getFluidState().isEmpty() || harmful(s);
                boolean floor = solid && !avoid && top <= 1 && (s.isCollisionShapeFullBlock(level, pos)
                    || (top >= 0.5 && shape.min(Direction.Axis.X) <= 0 && shape.max(Direction.Axis.X) >= 1
                        && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1));
                v = (solid ? SOLID : 0) | (avoid ? AVOID : 0) | (harm ? HARM : 0)
                    | (floor ? FLOOR | ((int) Math.round(top * 16) << 8) : 0);
            }
            cache.put(k, v);
            return v;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return (look(x, y, z) & SOLID) != 0;
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return (look(x, y, z) & AVOID) != 0;
        }

        @Override
        public boolean floor(int x, int y, int z) {
            return (look(x, y, z) & FLOOR) != 0;
        }

        @Override
        public double top(int x, int y, int z) {
            int v = look(x, y, z);
            return (v & FLOOR) != 0 ? (v >> 8) / 16.0 : 1;
        }

        /** Staying away from lava, cactus and the like, and from the edges of high drops. */
        @Override
        public double penalty(int x, int y, int z) {
            double cost = 0;
            for (int[] d : SIDES) {
                int nx = x + d[0], nz = z + d[1];
                if (((look(nx, y, nz) | look(nx, y - 1, nz)) & HARM) != 0) cost += 3;
                else if (!solid(nx, y, nz) && !solid(nx, y - 1, nz) && !solid(nx, y - 2, nz) && !solid(nx, y - 3, nz) && !solid(nx, y - 4, nz)) cost += 0.5;
            }
            return cost;
        }
    }
}
