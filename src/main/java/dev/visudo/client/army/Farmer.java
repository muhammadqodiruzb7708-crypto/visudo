package dev.visudo.client.army;

import dev.visudo.army.OrderKind;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Dehqon ishchi: belgilangan joy atrofidagi pishgan ekinni (bug'doy, sabzi, kartoshka, lavlagi) yig'adi, o'rniga yana ekadi,
 * bo'sh qolgan haydalgan yerga ham urug' sepadi va hosilni yaqindagi sandiqqa tashlaydi.
 */
final class Farmer {
    private static final int FULL = 24;

    private Farmer() {
    }

    static void tick(Unit u, Bot m, ServerLevel lv, long now) {
        u.label = OrderKind.FARM.title;
        BlockPos at = u.farmCell;
        if (at != null && !job(lv, m, at)) at = u.farmCell = null;
        if (at == null) {
            if (load(m) >= FULL && deliver(u, m, lv, now)) return;
            if (now < u.farmScan) return;
            at = u.farmCell = nearest(u, m, lv);
            if (at == null) {
                u.farmScan = now + 40;
                if (load(m) > 0) deliver(u, m, lv, now);
                else if (!Pilot.arrived(m, u.tx, u.ty, u.tz, 4)) Pilot.navTo(u, m, lv, u.tx, u.ty, u.tz, now);
                else u.label = "Ekin pishishini kutmoqda";
                return;
            }
        }
        if (m.getEyePosition().distanceToSqr(at.getX() + 0.5, at.getY() + 0.3, at.getZ() + 0.5) > 3.6 * 3.6) {
            Pilot.navTo(u, m, lv, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, now);
            if (u.stuck.check(now, m.getX(), m.getZ())) {
                u.farmCell = null;
                u.farmScan = now + 20;
            }
            return;
        }
        m.getNavigation().stop();
        m.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5);
        if (++u.farmTicks < 4) return;
        u.farmTicks = 0;
        m.swing(InteractionHand.MAIN_HAND);
        BlockState st = lv.getBlockState(at);
        if (st.getBlock() instanceof CropBlock crop) {
            List<ItemStack> drops = Block.getDrops(st, lv, at, null, m, m.getMainHandItem());
            lv.destroyBlock(at, false, m);
            for (ItemStack d : drops) Survivor.give(m, lv, d);
            sow(m, lv, at, crop);
        } else {
            sow(m, lv, at, seedOf(m));
        }
        u.farmCell = null;
    }

    private static void sow(Bot m, ServerLevel lv, BlockPos at, CropBlock crop) {
        if (crop == null || !lv.getBlockState(at).isAir()) return;
        Item seed = crop.asItem();
        if (m.getInventory().countItem(seed) < 1 || !crop.defaultBlockState().canSurvive(lv, at)) return;
        Survivor.removeItem(m, seed, 1);
        lv.setBlock(at, crop.defaultBlockState(), 3);
    }

    private static CropBlock seedOf(Bot m) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            if (!s.isEmpty() && Block.byItem(s.getItem()) instanceof CropBlock c) return c;
        }
        return null;
    }

    /** Pishgan ekin yoki (urug' bo'lsa) bo'sh haydalgan yer. */
    private static boolean job(ServerLevel lv, Bot m, BlockPos p) {
        BlockState st = lv.getBlockState(p);
        if (st.getBlock() instanceof CropBlock c) return c.isMaxAge(st);
        return st.isAir() && lv.getBlockState(p.below()).getBlock() instanceof FarmBlock && seedOf(m) != null;
    }

    private static BlockPos nearest(Unit u, Bot m, ServerLevel lv) {
        int r = (int) u.radius;
        BlockPos c = BlockPos.containing(u.tx, u.ty, u.tz), best = null;
        double bd = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -3, -r), c.offset(r, 3, r))) {
            double d = p.distToCenterSqr(m.position());
            if (d >= bd || !lv.hasChunkAt(p) || !job(lv, m, p)) continue;
            bd = d;
            best = p.immutable();
        }
        return best;
    }

    /** Sumkadagi hosil: har ekindan 16 dona urug' zaxirada qoladi. */
    private static int load(Bot m) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            if (!s.isEmpty() && !s.isDamageableItem()) n += spare(m, s);
        }
        return n;
    }

    private static int spare(Bot m, ItemStack s) {
        if (!(Block.byItem(s.getItem()) instanceof CropBlock)) return s.getCount();
        return Math.min(s.getCount(), Math.max(0, m.getInventory().countItem(s.getItem()) - 16));
    }

    /** Yaqindagi sandiq yoki bochkaga boradi va hosilni soladi. Sandiq yo'q bo'lsa false. */
    static boolean deliver(Unit u, Bot m, ServerLevel lv, long now) {
        int r = (int) u.radius + 4;
        BlockPos c = BlockPos.containing(u.tx, u.ty, u.tz), best = null;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -3, -r), c.offset(r, 3, r))) {
            if (!lv.getBlockState(p).hasBlockEntity()) continue;
            BlockEntity be = lv.getBlockEntity(p);
            if (!(be instanceof ChestBlockEntity) && !(be instanceof BarrelBlockEntity)) continue;
            if (best == null || p.distToCenterSqr(m.position()) < best.distToCenterSqr(m.position())) best = p.immutable();
        }
        if (best == null) return false;
        u.label = "Hosilni sandiqqa olib bormoqda";
        if (m.getEyePosition().distanceToSqr(best.getX() + 0.5, best.getY() + 0.5, best.getZ() + 0.5) > 3.8 * 3.8) {
            Pilot.navTo(u, m, lv, best.getX() + 0.5, best.getY(), best.getZ() + 0.5, now);
            return true;
        }
        m.getNavigation().stop();
        m.swing(InteractionHand.MAIN_HAND);
        Container box = (Container) lv.getBlockEntity(best);
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            int n = s.isEmpty() || s.isDamageableItem() ? 0 : spare(m, s);
            if (n > 0) s.shrink(n - put(box, s, n));
        }
        return false;
    }

    /** Sig'magan qismini qaytaradi. */
    private static int put(Container box, ItemStack what, int n) {
        for (int i = 0; i < box.getContainerSize() && n > 0; i++) {
            ItemStack in = box.getItem(i);
            if (in.isEmpty()) {
                box.setItem(i, what.copyWithCount(n));
                n = 0;
            } else if (ItemStack.isSameItemSameComponents(in, what)) {
                int k = Math.min(n, in.getMaxStackSize() - in.getCount());
                in.grow(k);
                n -= k;
            }
        }
        box.setChanged();
        return n;
    }
}
