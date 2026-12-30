package dev.visudo.client.army;

import dev.visudo.army.BreakTime;
import dev.visudo.army.Cells;
import dev.visudo.army.Kind;
import dev.visudo.army.OrderKind;
import dev.visudo.army.Scheduler;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Mining and building by a worker. The worker walks next to the block (never onto the cell it is working on), swings,
 * and after the time the block would take by hand the block changes. Mined blocks go to the owner's inventory; placed
 * blocks come from it (free in creative mode or with the "unlimited" supply setting).
 */
final class Worker {
    private Worker() {
    }

    static final class Task {
        final Scheduler.Job job;
        final boolean mine;
        int[] cells;
        final int total0;
        private int masonTotal;
        /** Cells that could not be worked on right now (somebody stood in them, no way there): tried again after the rest. */
        int[] later = new int[0];
        int pass;
        final Block block;
        final Item item;
        int idx, done, skipped;
        int progress, need;
        int approachTicks, blockedTicks, waitTicks;
        BlockPos stand;
        long lastProgressReport;
        boolean supplyNoted;
        /** Chizma quradigan ishda bor, qolganlarida null. */
        Mason.State mason;

        Task(Scheduler.Job job, boolean mine, int[] cells, Block block) {
            this.job = job;
            this.mine = mine;
            this.cells = cells;
            this.total0 = cells.length / 3;
            this.block = block;
            this.item = block == null ? null : block.asItem();
        }

        int total() {
            return mason != null ? masonTotal : total0;
        }

        int count() {
            return cells.length / 3;
        }

        void retryLater() {
            if (pass >= 2) {
                Worker.skip(this);
                return;
            }
            int[] n = java.util.Arrays.copyOf(later, later.length + 3);
            n[later.length] = cells[idx * 3];
            n[later.length + 1] = cells[idx * 3 + 1];
            n[later.length + 2] = cells[idx * 3 + 2];
            later = n;
            idx++;
            need = 0;
            progress = 0;
            blockedTicks = 0;
            approachTicks = 0;
            stand = null;
        }
    }

    /** Null when the job cannot be done at all; the note says why. */
    static Task create(Scheduler.Job job, String[] note) {
        boolean mine = job.spec.kind() == Kind.MINE;
        if (!mine && job.spec.blueprint() != null) {
            Task t = new Task(job, false, new int[0], null);
            t.mason = new Mason.State(job.spec.blueprint(), job.box, job.spec.wet());
            t.masonTotal = t.mason.size();
            return t;
        }
        Block block = null;
        if (!mine) {
            block = ArmyHub.blockOf(job.spec.block());
            if (block == null) {
                note[0] = "noma'lum blok";
                return null;
            }
        }
        int[] cells;
        try {
            cells = Cells.list(job.spec.box(), job.box, job.spec.shape(), mine);
        } catch (IllegalArgumentException e) {
            note[0] = "maydon juda katta";
            return null;
        }
        return new Task(job, mine, cells, block);
    }

    static void tick(Unit u, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        Task t = u.work;
        if (t == null) return;
        if (t.mason != null) {
            Mason.tick(u, t, m, lv, owner, now);
            return;
        }
        int budget = 64;
        while (budget-- > 0) {
            if (t.idx >= t.count()) {
                if (t.later.length > 0) {
                    t.cells = t.later;
                    t.later = new int[0];
                    t.idx = 0;
                    t.pass++;
                    continue;
                }
                finish(u, t);
                return;
            }
            BlockPos pos = new BlockPos(t.cells[t.idx * 3], t.cells[t.idx * 3 + 1], t.cells[t.idx * 3 + 2]);
            if (lv.isOutsideBuildHeight(pos.getY()) || !lv.hasChunkAt(pos)) {
                skip(t);
                continue;
            }
            BlockState st = lv.getBlockState(pos);
            boolean liquid = st.getBlock() instanceof LiquidBlock;
            if (t.mine) {
                if (st.isAir() || planned(t, pos, st)) {
                    advance(t);
                    continue;
                }
                if (!liquid && (st.hasBlockEntity() || st.getDestroySpeed(lv, pos) < 0)) {
                    skip(t);
                    continue;
                }
            } else {
                if (st.is(t.block)) {
                    advance(t);
                    continue;
                }
                if (!st.isAir() && !st.canBeReplaced()) {
                    skip(t);
                    continue;
                }
            }
            work(u, t, m, lv, owner, pos, st, liquid, now);
            report(t, now);
            return;
        }
        report(t, now);
    }

    /** Tozalash paytida chizmaga allaqachon mos turgan blokka tegilmaydi. */
    private static boolean planned(Task t, BlockPos pos, BlockState st) {
        return t.job.spec.blueprint() != null && matches(t.job.spec.blueprint(), pos, st);
    }

    static boolean matches(dev.visudo.army.Blueprint plan, BlockPos pos, BlockState st) {
        String state = plan.at(pos.getX(), pos.getY(), pos.getZ());
        if (state == null) return false;
        BlockState want = Blueprints.want(state).state();
        if (!st.is(want.getBlock())) return false;
        return want.getFluidState().isEmpty() || st.getFluidState().isSource(); // suv kataklari faqat manba bo'lsa tayyor
    }

    private static void work(Unit u, Task t, Bot m, ServerLevel lv, ServerPlayer owner, BlockPos pos, BlockState st, boolean liquid, long now) {
        if (!inReach(m, pos)) {
            if (t.stand == null) {
                t.stand = findStand(lv, m, pos, t.job.spec.box());
                t.approachTicks = 0;
                if (t.stand == null) {
                    t.retryLater();
                    return;
                }
            }
            if (++t.approachTicks > 240) {
                t.stand = null;
                t.retryLater();
                return;
            }
            u.label = t.mine ? "Qazishga bormoqda" : "Qurishga bormoqda";
            Pilot.navTo(u, m, lv, t.stand.getX() + 0.5, t.stand.getY(), t.stand.getZ() + 0.5, now);
            // A path ends about a block short of its goal: the last steps are walked straight, by the move control.
            double sx = t.stand.getX() + 0.5, sz = t.stand.getZ() + 0.5;
            double hd = Math.hypot(sx - m.getX(), sz - m.getZ());
            if (m.getNavigation().isDone() && hd > 0.3 && hd < 3.0 && Math.abs(m.getY() - t.stand.getY()) < 1.5) {
                m.getMoveControl().setWantedPosition(sx, t.stand.getY(), sz, 1.0);
            }
            if (u.stuck.check(now, m.getX(), m.getZ())) {
                u.lastNav = -100;
                if (++u.stuckEvents >= 3) {
                    u.stuckEvents = 0;
                    t.stand = null;
                    t.retryLater();
                }
            }
            return;
        }
        t.stand = null;
        u.stuck.reset();
        m.getNavigation().stop();
        m.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (t.mine) {
            u.label = OrderKind.MINE.title;
            if (t.need == 0) {
                t.need = liquid ? 2 : BreakTime.ticks(st.getDestroySpeed(lv, pos));
                t.progress = 0;
            }
            t.progress++;
            if (t.progress % 6 == 1) m.swing(InteractionHand.MAIN_HAND);
            lv.destroyBlockProgress(m.getId(), pos, Math.min(9, t.progress * 10 / t.need));
            if (t.progress >= t.need) {
                lv.destroyBlockProgress(m.getId(), pos, -1);
                harvest(m, lv, owner, pos, st, liquid);
                t.need = 0;
                t.done++;
                t.idx++;
            }
            return;
        }
        u.label = OrderKind.BUILD.title;
        if (blocked(lv, pos)) {
            if (++t.blockedTicks > 60) t.retryLater();
            return;
        }
        t.blockedTicks = 0;
        t.progress++;
        if (t.progress == 1) m.swing(InteractionHand.MAIN_HAND);
        if (t.progress < 4) return;
        if (!supply(owner, t.item)) {
            if (!t.supplyNoted) {
                t.supplyNoted = true;
                ArmyHub.say(ArmyHub.shortName(t.block) + " yetarli emas, inventarga qo'ying (10 soniya kutaman)");
            }
            t.progress = 3;
            if (++t.waitTicks > 200) {
                finishFatal(u, t, "material yetarli emas: " + ArmyHub.shortName(t.block));
            }
            return;
        }
        t.waitTicks = 0;
        t.supplyNoted = false;
        lv.setBlock(pos, t.block.defaultBlockState(), 3);
        m.swing(InteractionHand.MAIN_HAND);
        t.progress = 0;
        t.done++;
        t.idx++;
    }

    private static void harvest(Bot m, ServerLevel lv, ServerPlayer owner, BlockPos pos, BlockState st, boolean liquid) {
        if (liquid) {
            lv.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            return;
        }
        List<ItemStack> drops = Block.getDrops(st, lv, pos, null, m, ItemStack.EMPTY);
        lv.destroyBlock(pos, false, m);
        for (ItemStack s : drops) {
            ItemStack rest = s.copy();
            if (owner != null) owner.getInventory().add(rest);
            if (!rest.isEmpty()) Block.popResource(lv, pos, rest);
        }
    }

    private static boolean supply(ServerPlayer owner, Item item) {
        if (ArmyHub.unlimitedSupply() || (owner != null && owner.isCreative())) return true;
        if (owner == null) return false;
        Inventory inv = owner.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && s.is(item)) {
                s.shrink(1);
                return true;
            }
        }
        return false;
    }

    private static boolean blocked(ServerLevel lv, BlockPos pos) {
        return !lv.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty();
    }

    private static void advance(Task t) {
        t.done++;
        t.idx++;
        t.need = 0;
        t.progress = 0;
        t.stand = null;
    }

    private static void skip(Task t) {
        t.skipped++;
        t.idx++;
        t.need = 0;
        t.progress = 0;
        t.blockedTicks = 0;
        t.approachTicks = 0;
        t.stand = null;
    }

    static void report(Task t, long now) {
        if (now - t.lastProgressReport < 10) return;
        t.lastProgressReport = now;
        ArmyHub.progress(t.job.id, t.done + t.skipped, t.total());
    }

    static void finish(Unit u, Task t) {
        ArmyHub.progress(t.job.id, t.total(), t.total());
        String note = t.skipped == 0 ? "" : t.skipped + " ta blok o'tkazildi";
        ArmyHub.jobDone(u, note);
        u.idleHere();
    }

    private static void finishFatal(Unit u, Task t, String note) {
        ArmyHub.jobFailed(u, note, true);
        u.idleHere();
    }

    /** True when the block is in arm's reach and the worker is not standing in (or on) its cell. */
    static boolean inReach(Bot m, BlockPos p) {
        double cx = p.getX() + 0.5, cy = p.getY() + 0.5, cz = p.getZ() + 0.5;
        double dx = m.getX() - cx, dy = m.getEyeY() - cy, dz = m.getZ() - cz;
        if (dx * dx + dy * dy + dz * dz > 4.2 * 4.2) return false;
        boolean inColumn = Math.abs(dx) < 0.9 && Math.abs(dz) < 0.9;
        boolean overlaps = m.getY() - 1.2 < p.getY() + 1 && m.getY() + 1.95 > p.getY();
        return !(inColumn && overlaps);
    }

    private static boolean touches(dev.visudo.army.Box b, BlockPos f) {
        if (f.getX() < b.x1() || f.getX() > b.x2() || f.getZ() < b.z1() || f.getZ() > b.z2()) return false;
        return f.getY() + 1 >= b.y1() && f.getY() - 1 <= b.y2();
    }

    static boolean standable(ServerLevel lv, BlockPos f) {
        BlockState feet = lv.getBlockState(f);
        BlockState head = lv.getBlockState(f.above());
        BlockState floor = lv.getBlockState(f.below());
        return feet.getCollisionShape(lv, f).isEmpty() && feet.getFluidState().isEmpty()
            && head.getCollisionShape(lv, f.above()).isEmpty() && !floor.getCollisionShape(lv, f.below()).isEmpty();
    }

    /** The nearest free spot from where the cell can be reached, outside the cell's own column; null when there is none. */
    static BlockPos findStand(ServerLevel lv, Bot m, BlockPos cell, dev.visudo.army.Box work) {
        BlockPos best = pickStand(lv, m, cell, work);
        return best != null ? best : pickStand(lv, m, cell, null);
    }

    /** With a box, spots that touch the box (the unit would stand in blocks to be placed or on blocks to be mined) are left out. */
    private static BlockPos pickStand(ServerLevel lv, Bot m, BlockPos cell, dev.visudo.army.Box avoid) {
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dy = -2; dy <= 1; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos f = cell.offset(dx, dy, dz);
                    double ex = dx, ey = dy + 1.6 - 0.5, ez = dz;
                    if (ex * ex + ey * ey + ez * ez > 3.2 * 3.2) continue;
                    if (!lv.hasChunkAt(f) || !standable(lv, f)) continue;
                    if (avoid != null && touches(avoid, f)) continue;
                    double d = m.distanceToSqr(f.getX() + 0.5, f.getY(), f.getZ() + 0.5);
                    if (d < bd) {
                        bd = d;
                        best = f;
                    }
                }
            }
        }
        return best;
    }
}
