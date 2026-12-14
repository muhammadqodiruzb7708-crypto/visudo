package dev.visudo.client.modules;

import dev.visudo.core.Placement;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Puts a block in the world the way a player does: click on a neighbouring block's face with a block in hand. */
final class Place {
    private Place() {
    }

    private static final Direction[] FACES = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    /** A hotbar block that is fine to build with: a whole cube that does not fall and has no inventory or behaviour of its own. */
    static boolean buildable(ItemStack s) {
        if (s.isEmpty() || !(s.getItem() instanceof BlockItem bi)) return false;
        Block b = bi.getBlock();
        return !(b instanceof FallingBlock) && !(b instanceof EntityBlock)
            && b.defaultBlockState().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** First hotbar slot (0-8) holding one of the preferred items (in the order given), else any buildable block when {@code anyBlock}, else -1. */
    static int findSlot(LocalPlayer p, List<String> preferred, boolean anyBlock) {
        for (String want : preferred) {
            for (int i = 0; i < 9; i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (!s.isEmpty() && Inv.path(s).equals(want) && buildable(s)) return i;
            }
        }
        if (anyBlock) {
            for (int i = 0; i < 9; i++) if (buildable(p.getInventory().getItem(i))) return i;
        }
        return -1;
    }

    static boolean canReplace(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.isAir() || s.canBeReplaced();
    }

    private static boolean clickable(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return !s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty();
    }

    /** Whether {@code target} could be filled right now: it is free, nothing stands in it, and a neighbour is in reach to click on. */
    static boolean possible(Minecraft mc, BlockPos target) {
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || !canReplace(level, target)) return false;
        if (p.getBoundingBox().intersects(new AABB(target))) return false;
        int d = Placement.support((x, y, z) -> clickable(level, new BlockPos(x, y, z)), target.getX(), target.getY(), target.getZ());
        if (d < 0) return false;
        BlockPos support = target.offset(Placement.DIRS[d][0], Placement.DIRS[d][1], Placement.DIRS[d][2]);
        return Breaking.distSq(p, support) <= Breaking.reach(p) * Breaking.reach(p);
    }

    /** Clicks the held block onto the target cell. False when nothing could be done or the game refused. */
    static boolean place(Minecraft mc, BlockPos target) {
        if (!possible(mc, target)) return false;
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        int d = Placement.support((x, y, z) -> clickable(level, new BlockPos(x, y, z)), target.getX(), target.getY(), target.getZ());
        BlockPos support = target.offset(Placement.DIRS[d][0], Placement.DIRS[d][1], Placement.DIRS[d][2]);
        Direction face = FACES[d].getOpposite(); // the face of the neighbour that looks at the target
        Vec3 at = Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
        InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(at, face, support, false));
        if (r instanceof InteractionResult.Success) {
            p.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    /** Remembers the selected hotbar slot, switches, and puts it back on request. */
    static final class Hand {
        private int previous = -1;

        void select(LocalPlayer p, int slot) {
            int now = p.getInventory().getSelectedSlot();
            if (slot == now) return;
            if (previous < 0) previous = now;
            p.getInventory().setSelectedSlot(slot);
        }

        void restore(LocalPlayer p) {
            if (previous >= 0 && p != null) p.getInventory().setSelectedSlot(previous);
            previous = -1;
        }

        boolean switched() {
            return previous >= 0;
        }
    }

    static String name(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
    }
}
