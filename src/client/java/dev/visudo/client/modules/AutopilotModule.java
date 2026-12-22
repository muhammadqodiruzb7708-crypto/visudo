package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Pathfinder;
import dev.visudo.core.Pathfinder.Node;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Walks to a place by itself: plans a route over the blocks (A*), then turns the player and holds the movement keys
 * the way a person would. It presses keys only, so it needs the same room to move you do: it does not break or place
 * blocks, open doors, swim or climb. Start it with {@code /visudo goto x y z} (or from a waypoint); stop it with
 * {@code /visudo stop} or by switching the module off.
 */
public final class AutopilotModule extends Module {
    public static final int ANY_LEVEL = Integer.MIN_VALUE;
    private static String outcome = "idle";
    private static int lastReplans;

    private final BoolSetting sprint = add(new BoolSetting("sprint", "Yo'lda yugurib boradi.", true));
    private final IntSetting turn = add(new IntSetting("turn", "Bir tikda eng ko'pi bilan necha gradus buriladi.", 25, 5, 90));
    private final IntSetting search = add(new IntSetting("search", "Yo'l qidirishda ko'rib chiqiladigan eng ko'p katak.", 8000, 1000, 30000));
    private final IntSetting timeout = add(new IntSetting("timeout", "Eng ko'pi bilan necha soniya yuradi.", 180, 10, 900));

    private ClientLevel level;
    private boolean hasGoal;
    private int goalX, goalY, goalZ;
    private List<Node> path;
    private boolean complete;
    private int idx;
    private int ticks, plannedAt, airTicks, noPath, stuck, replans, retryAt;
    private double lastX, lastZ;
    private boolean announced, turned;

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

    public static int lastReplans() {
        return lastReplans;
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
        m.setGoal(x, y, z);
        return true;
    }

    public static void stop() {
        if (Modules.get("autopilot") instanceof AutopilotModule m && m.isEnabled()) Modules.setEnabled(m, false);
    }

    private void setGoal(int x, int y, int z) {
        Minecraft mc = Minecraft.getInstance();
        goalX = x;
        goalY = y;
        goalZ = z;
        hasGoal = true;
        path = null;
        idx = 0;
        ticks = plannedAt = airTicks = noPath = stuck = replans = retryAt = 0;
        announced = turned = false;
        outcome = "running";
        if (mc.player != null) {
            lastX = mc.player.getX();
            lastZ = mc.player.getZ();
        }
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) throw new IllegalStateException("not in a world");
        level = mc.level;
        hasGoal = false;
        path = null;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (outcome.equals("running")) outcome = "stopped";
        lastReplans = replans;
        hasGoal = false;
        path = null;
        level = null;
        if (mc.getWindow() != null) KeyMapping.setAll(); // keys go back to what the hands are really doing
    }

    private void finish(String result, String message) {
        outcome = result;
        Chat.info(message);
        Modules.setEnabled(this, false);
    }

    private static void release(Minecraft mc) {
        var o = mc.options;
        o.keyUp.setDown(false);
        o.keySprint.setDown(false);
        o.keyJump.setDown(false);
    }

    /** The cell the feet are in. On dirt path or soul sand the player stands a little below the next block. */
    private static int feet(LocalPlayer p) {
        return Mth.floor(p.getY() + 0.25);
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
        if (mc.screen != null) { // a menu or chat is open: stand still until it closes
            release(mc);
            return;
        }
        if (++ticks > timeout.get() * 20) {
            finish("failed", "Vaqt tugadi, to'xtadim.");
            return;
        }
        double dist = Math.hypot(goalX + 0.5 - p.getX(), goalZ + 0.5 - p.getZ());
        if (dist < 1.0 && (goalY == ANY_LEVEL || Math.abs(p.getY() - goalY) < 0.75)) {
            finish("arrived", "Yetib keldim.");
            return;
        }
        boolean stale = !complete && ticks - plannedAt >= 40 && (p.onGround() || p.isInWater()); // never mid-jump
        if (path == null || stale || offPath(p)) {
            if (ticks < retryAt) {
                release(mc);
                return;
            }
            if (!plan(mc, p)) return;
            if (path == null) return;
        }
        follow(mc, p);
        watchProgress(p);
    }

    /** True when the player is nowhere near the route any more (pushed, fell, teleported). */
    private boolean offPath(LocalPlayer p) {
        if (path == null || !p.onGround()) return false;
        int from = Math.max(0, idx - 2), to = Math.min(path.size() - 1, idx + 4);
        double best = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) {
            Node n = path.get(i);
            best = Math.min(best, Math.hypot(n.x() + 0.5 - p.getX(), n.z() + 0.5 - p.getZ()));
        }
        return best > 3.5 || Math.abs(p.getY() - path.get(Math.min(idx, path.size() - 1)).y()) > 5;
    }

    /** Plans a route from where the player stands. False when the trip ended. */
    private boolean plan(Minecraft mc, LocalPlayer p) {
        if (!p.onGround() && airTicks++ < 40) { // let a fall finish first
            path = null;
            release(mc);
            return true;
        }
        airTicks = 0;
        WorldTerrain terrain = new WorldTerrain(mc.level);
        Node start = new Node(p.getBlockX(), feet(p), p.getBlockZ());
        Pathfinder.Result r = Pathfinder.find(terrain, start, goalX, goalY, goalZ, search.get());
        plannedAt = ticks;
        replans++;
        lastReplans = replans;
        path = r.path();
        complete = r.complete();
        idx = 0;
        if (path.size() <= 1 && !complete) {
            path = null;
            retryAt = ticks + 20; // give chunks a second to load
            release(mc);
            if (++noPath >= 3) {
                finish("failed", "Yo'l topilmadi (to'siq bor yoki joy hali yuklanmagan).");
                return false;
            }
            return true;
        }
        noPath = 0;
        if (!announced) {
            announced = true;
            Chat.info(complete ? "Yo'l topildi: " + (path.size() - 1) + " qadam." : "Yo'l to'liq topilmadi, eng yaqin joygacha boraman.");
        }
        return true;
    }

    private void follow(Minecraft mc, LocalPlayer p) {
        while (idx < path.size() - 1) {
            Node n = path.get(idx);
            double dx = n.x() + 0.5 - p.getX(), dz = n.z() + 0.5 - p.getZ();
            boolean rose = idx > 0 && n.y() > path.get(idx - 1).y();
            if (dx * dx + dz * dz < 0.36 && (!rose || p.getY() >= n.y() - 0.2)) idx++;
            else break;
        }
        Node t = path.get(idx);
        double dx = t.x() + 0.5 - p.getX(), dz = t.z() + 0.5 - p.getZ();
        double flat = Math.hypot(dx, dz);
        if (idx == path.size() - 1 && flat < 0.6 && !complete) { // the closest point was reached: look further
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
        o.keyJump.setDown(forward && p.onGround() && t.y() > feet(p) && flat < 1.3);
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
            if (++stuck >= 3) finish("failed", "Tiqilib qoldim, to'xtadim.");
        }
    }

    /** The loaded world as the pathfinder sees it. One instance per planning run; looks are cached. */
    private static final class WorldTerrain implements Pathfinder.Terrain {
        private static final byte SOLID = 1, AVOID = 2, FLOOR = 4;
        private final ClientLevel level;
        private final int minY;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final Map<Long, Byte> cache = new HashMap<>();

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

        /** A full block, or one covering the whole cell that is at most an eighth lower (dirt path, farmland). */
        private boolean walkable(BlockState s, VoxelShape shape) {
            if (s.isCollisionShapeFullBlock(level, pos)) return true;
            return shape.min(Direction.Axis.X) <= 0 && shape.max(Direction.Axis.X) >= 1
                && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1
                && shape.max(Direction.Axis.Y) >= 0.875 && shape.max(Direction.Axis.Y) <= 1;
        }

        private byte look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            Byte have = cache.get(k);
            if (have != null) return have;
            byte v;
            pos.set(x, y, z);
            if (y < minY) {
                v = SOLID; // below the world: a wall, never a floor
            } else if (!level.hasChunkAt(pos)) {
                v = SOLID; // not loaded yet: unknown counts as a wall
            } else {
                BlockState s = level.getBlockState(pos);
                VoxelShape shape = s.getCollisionShape(level, pos);
                boolean solid = !shape.isEmpty();
                boolean avoid = !s.getFluidState().isEmpty() || harmful(s);
                v = (byte) ((solid ? SOLID : 0) | (avoid ? AVOID : 0) | (solid && !avoid && walkable(s, shape) ? FLOOR : 0));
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
    }
}
