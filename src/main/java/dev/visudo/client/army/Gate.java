package dev.visudo.client.army;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Eshik va darvozalar: qo'l bilan ochiladiganini ochadi, temir eshik uchun yonidagi tugma yoki richagni bosadi, o'zi ochganini
 * o'tib bo'lgach yopadi. Qaysi yog'och yoki misdan ekani ahamiyatsiz: blokning o'z xossasiga qaraladi.
 */
final class Gate {
    private static final int SWITCH = 3;

    /** Bot ochgan eshik. */
    record Opened(BlockPos at, int tick) {
    }

    private Gate() {
    }

    /** Qo'l bilan ochiladigan eshik yoki darvoza. */
    static boolean handy(BlockState s) {
        return s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof DoorBlock d && d.type().canOpenByHand();
    }

    /** Shu eshikdan o'tsa bo'ladimi: qo'l bilan, ochiq turgan yoki yonida tugmasi (richagi) bor temir eshik. */
    static boolean opens(BlockGetter lv, BlockPos p, BlockState s) {
        if (handy(s)) return true;
        return s.getBlock() instanceof DoorBlock && (s.getValue(BlockStateProperties.OPEN) || control(lv, p) != null);
    }

    /** Eshikdan qaysi o'q bo'ylab o'tiladi: 0 - x, 1 - z, eshik bo'lmasa -1. */
    static int axis(BlockState s) {
        if (!(s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock)) return -1;
        return s.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == Direction.Axis.X ? 0 : 1;
    }

    /** Temir eshik yonidagi tugma yoki richag. */
    private static BlockPos control(BlockGetter lv, BlockPos door) {
        BlockPos best = null;
        for (BlockPos q : BlockPos.betweenClosed(door.offset(-SWITCH, -1, -SWITCH), door.offset(SWITCH, 2, SWITCH))) {
            BlockState s = lv.getBlockState(q);
            if ((s.getBlock() instanceof ButtonBlock || s.getBlock() instanceof LeverBlock) && (best == null || q.distSqr(door) < best.distSqr(door))) best = q.immutable();
        }
        return best;
    }

    /** Yo'lidagi katakda yopiq eshik bo'lsa, qo'li yetganda ochadi. */
    static void open(Bot m, ServerLevel lv, int x, int y, int z) {
        for (int dy = 0; dy <= 1; dy++) {
            BlockPos p = new BlockPos(x, y + dy, z);
            BlockState s = lv.getBlockState(p);
            if (axis(s) < 0 || s.getValue(BlockStateProperties.OPEN) || m.getEyePosition().distanceToSqr(Vec3.atCenterOf(p)) > 4.5 * 4.5) continue;
            if (handy(s)) {
                use(m, lv, p);
                BlockPos low = s.getBlock() instanceof DoorBlock && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? p.below() : p;
                m.opened.removeIf(o -> o.at.equals(low));
                m.opened.add(new Opened(low, m.tickCount));
                return;
            }
            BlockPos c = control(lv, p);
            if (c == null || m.tickCount - m.pressedAt < 15 || m.getEyePosition().distanceToSqr(Vec3.atCenterOf(c)) > 4.5 * 4.5) continue;
            m.pressedAt = m.tickCount;
            use(m, lv, c);
            return;
        }
    }

    private static void use(Bot m, ServerLevel lv, BlockPos p) {
        m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        lv.getBlockState(p).useWithoutItem(lv, m, new BlockHitResult(Vec3.atCenterOf(p), Direction.UP, p, false));
        m.swing(InteractionHand.MAIN_HAND);
    }

    /** O'zi ochgan eshikni ortidan yopadi (boshqalar o'tayotgan bo'lsa kutadi): moblar kirib kelmasin. */
    static void behind(Bot m, ServerLevel lv) {
        if (m.opened.isEmpty()) return;
        List<Opened> done = new ArrayList<>();
        for (Opened o : m.opened) {
            BlockState s = lv.getBlockState(o.at);
            double d = m.getEyePosition().distanceTo(Vec3.atCenterOf(o.at));
            if (!handy(s) || !s.getValue(BlockStateProperties.OPEN) || d > 4.5 || m.tickCount - o.tick > 200) {
                done.add(o);
                continue;
            }
            if (d < 2 || m.tickCount - o.tick < 10) continue;
            if (!lv.getEntitiesOfClass(LivingEntity.class, new AABB(o.at).inflate(2.5, 1, 2.5), e -> e != m && (e instanceof net.minecraft.world.entity.player.Player)).isEmpty()) continue;
            if (!lv.getEntitiesOfClass(LivingEntity.class, new AABB(o.at).expandTowards(0, 1, 0)).isEmpty()) continue;
            use(m, lv, o.at);
            done.add(o);
        }
        m.opened.removeAll(done);
    }
}
