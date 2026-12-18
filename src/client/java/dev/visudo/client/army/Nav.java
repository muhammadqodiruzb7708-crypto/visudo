package dev.visudo.client.army;

import dev.visudo.core.Pathfinder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Walks a bot along a route found by the block-grid pathfinder. The bot supplies the walking itself (see Bot.walkTo). */
final class Nav {
    private final Bot bot;
    private List<Pathfinder.Node> path = List.of();
    private int idx;
    private boolean active;
    private double speed = 1.0;

    Nav(Bot bot) {
        this.bot = bot;
    }

    boolean isDone() {
        return !active;
    }

    void stop() {
        active = false;
        path = List.of();
        idx = 0;
    }

    /** Plans a route to the point. When no route is found the bot just walks straight at the point. */
    boolean moveTo(double x, double y, double z, double speed) {
        if (!(bot.level() instanceof ServerLevel lv)) return false;
        this.speed = speed;
        Terr t = new Terr(lv);
        Pathfinder.Node start = new Pathfinder.Node(bot.getBlockX(), (int) Math.floor(bot.getY() + 0.05), bot.getBlockZ());
        int gx = (int) Math.floor(x), gz = (int) Math.floor(z), gy = (int) Math.floor(y + 0.05);
        int goalY = Pathfinder.standable(t, gx, gy, gz) ? gy : Integer.MIN_VALUE;
        Pathfinder.Result r = Pathfinder.find(t, start, gx, goalY, gz, 2500);
        List<Pathfinder.Node> p = r.path();
        if (p.size() > 1) {
            path = p;
        } else {
            // Slabs, stairs, farmland and the like are not "floor" for the pathfinder: walk straight and let the bot jump.
            path = List.of(start, new Pathfinder.Node(gx, gy, gz));
        }
        idx = 1;
        active = true;
        return r.complete();
    }

    /** One tick of walking along the route. */
    void drive() {
        if (!active) return;
        while (idx < path.size()) {
            Pathfinder.Node n = path.get(idx);
            double dh = Math.hypot(n.x() + 0.5 - bot.getX(), n.z() + 0.5 - bot.getZ());
            boolean last = idx == path.size() - 1;
            if (dh < (last ? 0.3 : 0.5) && Math.abs(n.y() - bot.getY()) < 1.3) idx++;
            else break;
        }
        if (idx >= path.size()) {
            stop();
            return;
        }
        Pathfinder.Node n = path.get(idx);
        boolean far = path.size() - idx > 6;
        bot.walkTo(n.x() + 0.5, n.z() + 0.5, n.y(), (float) Math.min(1.0, speed), far && speed > 1.1);
    }

    /** The loaded world as the pathfinder sees it. One instance per planning run; looks are cached. */
    private static final class Terr implements Pathfinder.Terrain {
        private static final byte SOLID = 1, AVOID = 2, FLOOR = 4;
        private final ServerLevel level;
        private final int minY;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final Map<Long, Byte> cache = new HashMap<>();

        Terr(ServerLevel level) {
            this.level = level;
            this.minY = level.getMinY();
        }

        private static boolean harmful(BlockState s) {
            return s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.CAMPFIRE)
                || s.is(Blocks.SOUL_CAMPFIRE) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POINTED_DRIPSTONE);
        }

        private byte look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            Byte have = cache.get(k);
            if (have != null) return have;
            byte v;
            pos.set(x, y, z);
            if (y < minY) {
                v = SOLID;
            } else if (!level.hasChunkAt(pos)) {
                v = SOLID; // not loaded: unknown counts as a wall
            } else {
                BlockState s = level.getBlockState(pos);
                boolean solid = !s.getCollisionShape(level, pos).isEmpty();
                boolean avoid = !s.getFluidState().isEmpty() || harmful(s);
                v = (byte) ((solid ? SOLID : 0) | (avoid ? AVOID : 0) | (solid && !avoid && s.isCollisionShapeFullBlock(level, pos) ? FLOOR : 0));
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
