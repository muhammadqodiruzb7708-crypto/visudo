package dev.visudo.client.army;

import dev.visudo.core.Pathfinder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Walks a bot along a route found by the block-grid pathfinder. The bot supplies the walking itself (see Bot.walkTo).
 *
 * <p>The route is checked while walking: a bot that is pushed off it plans again; a bot that does not get anywhere jumps,
 * then plans a route that may dig through leaves, earth, stone and trees, and opens wooden doors and gates on its way.
 */
final class Nav {
    private static final int PLANS_PER_TICK = 3;
    private static long budgetTick = -1;
    private static int budgetUsed;
    /** Yo'l qidirishga ketgan vaqt (ns). Har tickda shuncha "to'lanadi", qarz bor paytda yangi qidiruv kutadi: server qotmaydi. */
    private static final long NANOS_PER_TICK = 4_000_000L;
    private static long debt;

    private final Bot bot;
    private List<Pathfinder.Node> path = List.of();
    private int idx;
    private boolean active;
    private double speed = 1.0;
    private double gx, gy, gz;
    private boolean viaDig;
    private boolean forceDig;
    /** Kovlab o'tish mumkin bo'lmagan kataklar (qurilayotgan bino); null - cheklov yo'q. */
    java.util.function.Predicate<BlockPos> keep;
    private final Set<Long> banned = new HashSet<>();
    private int lastPlan = -100;
    private int watchTick;
    private double watchX, watchY, watchZ;
    private int stalls;
    private int boost;
    private BlockPos digPos;
    private int progress, need;

    Nav(Bot bot) {
        this.bot = bot;
    }

    /** Path searches cost time on the server thread, so only a few are allowed in one tick, over all units. */
    static boolean reserve(ServerLevel lv) {
        roll(lv);
        if (debt > 0 || budgetUsed >= PLANS_PER_TICK) return false;
        budgetUsed++;
        return true;
    }

    private static void roll(ServerLevel lv) {
        long t = lv.getServer().getTickCount();
        if (t == budgetTick) return;
        debt = t < budgetTick ? 0 : Math.max(0, debt - NANOS_PER_TICK * (t - budgetTick));
        budgetTick = t;
        budgetUsed = 0;
    }

    /** Shu tickda yo'l qidirishga vaqt qolganmi (qidiruvni bo'lib-bo'lib bajaradiganlar uchun). */
    static boolean solvent(ServerLevel lv) {
        roll(lv);
        return debt < NANOS_PER_TICK;
    }

    static void charge(long nanos) {
        debt += nanos;
    }

    boolean isDone() {
        return !active;
    }

    void stop() {
        active = false;
        path = List.of();
        idx = 0;
        viaDig = false;
        forceDig = false;
        stalls = 0;
        digPos = null;
        need = 0;
        progress = 0;
    }

    /** Plans a route to the point. When no route is found the bot just walks straight at the point. */
    boolean moveTo(double x, double y, double z, double speed) {
        if (!(bot.level() instanceof ServerLevel)) return false;
        this.speed = speed;
        boolean same = active && Math.abs(x - gx) < 1.0 && Math.abs(z - gz) < 1.0 && Math.abs(y - gy) < 2.0;
        gx = x;
        gy = y;
        gz = z;
        if (!same) {
            forceDig = false;
            stalls = 0;
            banned.clear();
        }
        return plan(!same);
    }

    /** {@code from} da turgan bot (u yerda hali hech narsa bo'lmasa ham) kovlamasdan {@code to} ga yurib bora oladimi. */
    boolean connects(ServerLevel lv, BlockPos from, BlockPos to) {
        long t0 = System.nanoTime();
        boolean ok = Pathfinder.find(new Terr(lv, false, Set.of(), keep), new Pathfinder.Node(from.getX(), from.getY(), from.getZ()),
            to.getX(), to.getY(), to.getZ(), 3000).complete();
        debt += System.nanoTime() - t0;
        return ok;
    }

    /** Plans again from here; {@code freshWatch} restarts the "is it getting anywhere" check. */
    private boolean plan(boolean freshWatch) {
        long t0 = System.nanoTime();
        try {
            return search(freshWatch);
        } finally {
            debt += System.nanoTime() - t0;
        }
    }

    private boolean search(boolean freshWatch) {
        ServerLevel lv = (ServerLevel) bot.level();
        lastPlan = bot.tickCount;
        Pathfinder.Node start = new Pathfinder.Node(bot.getBlockX(), (int) Math.floor(bot.getY() + 0.05), bot.getBlockZ());
        int ex = (int) Math.floor(gx), ez = (int) Math.floor(gz), ey = (int) Math.floor(gy + 0.05);
        double hd = Math.hypot(gx - bot.getX(), gz - bot.getZ());
        int nodes = (int) Math.min(5000, 2000 + hd * 75);
        Terr t = new Terr(lv, false, banned, keep);
        int goalY = Pathfinder.standable(t, ex, ey, ez) ? ey : Integer.MIN_VALUE;
        Pathfinder.Result r = Pathfinder.find(t, start, ex, goalY, ez, nodes);
        boolean dug = false;
        if (!r.complete() && (forceDig || hd <= 40)) {
            Terr d = new Terr(lv, true, banned, keep);
            int dy = Pathfinder.standable(d, ex, ey, ez) ? ey : Integer.MIN_VALUE;
            Pathfinder.Result r2 = Pathfinder.find(d, start, ex, dy, ez, nodes + 1500);
            if (r2.complete() && r2.path().size() > 1) {
                r = r2;
                dug = true;
            }
        }
        List<Pathfinder.Node> p = r.path();
        if (p.size() > 1) {
            path = p;
        } else {
            // Nothing usable: walk straight and let the stall logic jump and dig.
            path = List.of(start, new Pathfinder.Node(ex, ey, ez));
        }
        viaDig = dug;
        idx = 1;
        active = true;
        if (freshWatch) {
            watchTick = bot.tickCount;
            watchX = bot.getX();
            watchZ = bot.getZ();
        }
        return r.complete();
    }

    /** One tick of walking along the route. */
    void drive() {
        if (!active) return;
        ServerLevel lv = (ServerLevel) bot.level();
        while (idx < path.size()) {
            Pathfinder.Node n = path.get(idx);
            double dh = Math.hypot(n.x() + 0.5 - bot.getX(), n.z() + 0.5 - bot.getZ());
            boolean last = idx == path.size() - 1;
            // yuqoriga sakraganda avval qo'nadi: havoda keyingi nuqtaga burilsa, blokning chetidan o'tib yiqiladi
            if (idx > 0 && n.y() > path.get(idx - 1).y() && !bot.onGround() && !bot.isInWater() && !bot.onClimbable()) break;
            if (dh < (last ? 0.3 : 0.5) && Math.abs(n.y() - bot.getY()) < 1.3) idx++;
            else break;
        }
        if (idx >= path.size()) {
            stop();
            return;
        }
        Pathfinder.Node n = path.get(idx);
        Pathfinder.Node prev = path.get(idx - 1);
        double dev = Math.hypot(n.x() + 0.5 - bot.getX(), n.z() + 0.5 - bot.getZ());
        boolean adjacent = Math.abs(n.x() - prev.x()) <= 1 && Math.abs(n.z() - prev.z()) <= 1;
        if (adjacent && (dev > 3.2 || bot.getY() < Math.min(prev.y(), n.y()) - 2.2) && bot.tickCount - lastPlan > 10 && reserve(lv)) {
            plan(true); // pushed off the route (water, knock-back, a fall)
            return;
        }
        if (adjacent) {
            BlockPos blocker = firstBlocker(lv, prev, n);
            if (blocker != null) {
                BlockState bs = lv.getBlockState(blocker);
                if (viaDig && (keep == null || !keep.test(blocker)) && breakable(lv, blocker, bs) && bot.getEyePosition().distanceToSqr(Vec3.atCenterOf(blocker)) < 5.5 * 5.5) {
                    breakBlock(lv, blocker, bs);
                    watchTick = bot.tickCount;
                    watchX = bot.getX();
                    watchZ = bot.getZ();
                    return;
                }
                if (bot.tickCount - lastPlan > 10 && reserve(lv)) plan(false);
                return;
            }
            Gate.open(bot, lv, n.x(), n.y(), n.z());
            if (idx + 1 < path.size()) Gate.open(bot, lv, path.get(idx + 1).x(), path.get(idx + 1).y(), path.get(idx + 1).z());
        }
        if (!adjacent && idx > 0 && n.y() == prev.y() && Math.abs(n.x() - prev.x()) + Math.abs(n.z() - prev.z()) == 2) { // bir blokli jar: sakrab o'tadi
            bot.sure = true;
            if (Math.hypot(prev.x() + 0.5 - bot.getX(), prev.z() + 0.5 - bot.getZ()) > 0.3 && dev > 0.9) bot.hop = true;
        }
        boolean far = path.size() - idx > 6;
        bot.walkTo(n.x() + 0.5, n.z() + 0.5, n.y(), (float) Math.min(1.0, speed), far && speed > 1.1);
        if (bot.onClimbable() && n.y() > bot.getY() + 0.1) bot.setJumping(true); // narvonda yuqoriga
        else if (n.x() == prev.x() && n.z() == prev.z() && n.y() < prev.y()) bot.zza = Math.min(bot.zza, 0.2f); // narvondan pastga sirg'aladi
        if (boost > 0) {
            boost--;
            if (bot.onGround()) bot.setJumping(true);
        }
        watch(lv);
    }

    /** Notices a bot that is not getting anywhere: first a jump and a new route, then a route that digs, then it gives up. */
    private void watch(ServerLevel lv) {
        if (bot.tickCount - watchTick < 30) return;
        double moved = Math.hypot(bot.getX() - watchX, bot.getZ() - watchZ) + (bot.onClimbable() ? Math.abs(bot.getY() - watchY) : 0);
        watchY = bot.getY();
        watchTick = bot.tickCount;
        watchX = bot.getX();
        watchZ = bot.getZ();
        if (moved >= 0.3) {
            stalls = 0;
            return;
        }
        stalls++;
        if (stalls == 1) {
            boost = 12;
            if (reserve(lv)) plan(true);
        } else if (stalls == 2) {
            forceDig = true;
            if (idx < path.size()) {
                Pathfinder.Node n = path.get(idx);
                banned.add(BlockPos.asLong(n.x(), n.y(), n.z())); // that cell does not work in practice: plan around it
            }
            if (reserve(lv)) plan(true);
        } else {
            stop();
        }
    }

    // ---- digging and doors ----

    /** The first cell of the next step that has to be cleared (a solid cell in the body's way), or null. */
    private BlockPos firstBlocker(ServerLevel lv, Pathfinder.Node a, Pathfinder.Node b) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int top = Math.max(b.y() + 1, a.y() + 1);
        for (int y = b.y(); y <= top; y++) {
            p.set(b.x(), y, b.z());
            if (Terr.blocks(lv, p, lv.getBlockState(p))) return p.immutable();
        }
        if (b.y() > a.y()) {
            p.set(a.x(), a.y() + 2, a.z());
            if (Terr.blocks(lv, p, lv.getBlockState(p))) return p.immutable();
        }
        return null;
    }

    static boolean breakable(ServerLevel lv, BlockPos pos, BlockState s) {
        return Terr.breakable(lv, pos, s);
    }

    private void breakBlock(ServerLevel lv, BlockPos pos, BlockState st) {
        if (!pos.equals(digPos)) {
            digPos = pos;
            progress = 0;
            need = 0;
        }
        bot.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        holdBest(bot, lv, pos, st);
        if (need == 0) {
            float per = st.getDestroyProgress(bot, lv, pos);
            need = per <= 0 ? 600 : Math.max(1, (int) Math.ceil(1.0f / per));
            progress = 0;
        }
        progress++;
        if (progress % 6 == 1) bot.swing(InteractionHand.MAIN_HAND);
        lv.destroyBlockProgress(bot.getId(), pos, Math.min(9, progress * 10 / need));
        if (progress < need) return;
        lv.destroyBlockProgress(bot.getId(), pos, -1);
        Survivor.harvest(bot, lv, pos, st);
        digPos = null;
        need = 0;
        progress = 0;
    }

    /** Selects the hotbar slot whose item breaks the block fastest. */
    static void holdBest(Bot m, ServerLevel lv, BlockPos pos, BlockState st) {
        int best = m.getInventory().getSelectedSlot();
        float speed = m.getInventory().getItem(best).getDestroySpeed(st);
        for (int i = 0; i < 9; i++) {
            ItemStack it = m.getInventory().getItem(i);
            if (it.isEmpty()) continue;
            float sp = it.getDestroySpeed(st);
            if (sp > speed + 0.01f) {
                speed = sp;
                best = i;
            }
        }
        if (best != m.getInventory().getSelectedSlot()) m.getInventory().setSelectedSlot(best);
    }

    // ---- the world as the pathfinder sees it ----

    /** The loaded world as the pathfinder sees it. One instance per planning run; looks are cached. */
    static final class Terr implements Pathfinder.Terrain {
        private static final byte SOLID = 1, AVOID = 2, FLOOR = 4, WET = 8, DIG = 16, CLIMB = 32;
        private static final double DIG_COST = 3.0, WADE_COST = 1.2;
        private final ServerLevel level;
        private final boolean dig;
        private final int minY;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final Map<Long, Byte> cache = new HashMap<>();
        private final Set<Long> banned;
        private final java.util.function.Predicate<BlockPos> keep;

        Terr(ServerLevel level, boolean dig, Set<Long> banned, java.util.function.Predicate<BlockPos> keep) {
            this.keep = keep;
            this.level = level;
            this.dig = dig;
            this.banned = banned;
            this.minY = level.getMinY();
        }

        static boolean harmful(BlockState s) {
            return s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.CAMPFIRE)
                || s.is(Blocks.SOUL_CAMPFIRE) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POINTED_DRIPSTONE)
                || s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_GATEWAY); // portallar zararsiz, lekin boshqa olamga olib ketadi
        }

        static double shapeTop(ServerLevel lv, BlockPos p, BlockState s) {
            VoxelShape sh = s.getCollisionShape(lv, p);
            return sh.isEmpty() ? 0.0 : sh.max(Direction.Axis.Y);
        }

        /** True when the cell stops a walking body: a collision more than a step (0.6) high that is not a door. */
        static boolean blocks(ServerLevel lv, BlockPos p, BlockState s) {
            if (s.is(BlockTags.CLIMBABLE) || Gate.opens(lv, p, s)) return false;
            return shapeTop(lv, p, s) > 0.6;
        }

        /** Blocks a bot may dig through when it is in the way: leaves, trees, earth, sand, gravel, snow, plain stone. */
        static boolean breakable(ServerLevel lv, BlockPos p, BlockState s) {
            if (s.hasBlockEntity() || s.getDestroySpeed(lv, p) < 0) return false;
            if (!(s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(BlockTags.MINEABLE_WITH_SHOVEL) || s.is(BlockTags.BASE_STONE_OVERWORLD))) return false;
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
            for (Direction d : Direction.values()) {
                q.setWithOffset(p, d);
                if (!lv.getFluidState(q).isEmpty()) return false; // never open a way to water or lava
            }
            return true;
        }

        private byte look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            Byte have = cache.get(k);
            if (have != null) return have;
            byte v;
            pos.set(x, y, z);
            if (y < minY || banned.contains(k)) {
                v = SOLID;
            } else if (!level.hasChunkAt(pos)) {
                v = SOLID; // not loaded: unknown counts as a wall
            } else {
                BlockState s = level.getBlockState(pos);
                boolean lava = s.getFluidState().is(FluidTags.LAVA);
                boolean water = s.getFluidState().is(FluidTags.WATER);
                double top = shapeTop(level, pos, s);
                boolean climb = s.is(BlockTags.CLIMBABLE), solid = !climb && top > 0.6 && !Gate.opens(level, pos, s);
                boolean avoid = lava || harmful(s);
                boolean floor = top > 0.05 && top <= 1.0001 && !avoid && !climb;
                int f = 0;
                if (avoid) f |= AVOID;
                if (floor) f |= FLOOR;
                if (water && !avoid) f |= WET;
                if (climb && !avoid) f |= CLIMB;
                if (solid) {
                    if (dig && !avoid && (keep == null || !keep.test(pos.immutable())) && breakable(level, pos.immutable(), s)) f |= DIG;
                    else f |= SOLID;
                }
                v = (byte) f;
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

        /** How high the top of a floor block is inside its cell (a bottom slab: 0.5). */
        @Override
        public double top(int x, int y, int z) {
            pos.set(x, y, z);
            if (y < minY || !level.hasChunkAt(pos)) return 1.0;
            double t = shapeTop(level, pos, level.getBlockState(pos));
            return t <= 0.0 ? 1.0 : Math.min(1.0, t);
        }

        @Override
        public boolean wet(int x, int y, int z) {
            return (look(x, y, z) & WET) != 0;
        }

        /** Chuqur suv ustida suzib o'tiladi. */
        @Override
        public boolean water(int x, int y, int z) {
            return wet(x, y, z);
        }

        @Override
        public boolean climbable(int x, int y, int z) {
            return (look(x, y, z) & CLIMB) != 0;
        }

        @Override
        public boolean diggable(int x, int y, int z) {
            return (look(x, y, z) & DIG) != 0;
        }

        @Override
        public int doorAxis(int x, int y, int z) {
            pos.set(x, y, z);
            return y < minY || !level.hasChunkAt(pos) ? -1 : Gate.axis(level.getBlockState(pos));
        }

        @Override
        public double extra(int x, int y, int z) {
            byte b = look(x, y, z);
            if ((b & DIG) != 0) return DIG_COST;
            return (b & WET) != 0 ? WADE_COST : 0.0;
        }
    }
}
