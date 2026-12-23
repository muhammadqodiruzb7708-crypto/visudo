package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * While you go down a shaft (falling, or climbing down), puts ladders from the hotbar on a wall beside you: in the cell
 * of your feet and in the one below. Clicks like a player does, then goes back to the old slot.
 */
public final class AutoLadderModule extends Module {
    private final Place.Hand hand = new Place.Hand();

    public AutoLadderModule() {
        super("auto-ladder", "Chuqurga tushayotganda devorga narvon qo'yadi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (p.onGround() || p.getAbilities().flying || p.isPassenger() || p.getDeltaMovement().y > -0.1) {
            hand.restore(p);
            return;
        }
        int slot = -1;
        for (int i = 0; i < 9 && slot < 0; i++) {
            if (p.getInventory().getItem(i).is(Items.LADDER)) slot = i;
        }
        if (slot < 0) {
            hand.restore(p);
            return;
        }
        BlockPos feet = p.blockPosition();
        if (!put(mc, p, feet, slot)) put(mc, p, feet.below(), slot);
    }

    private boolean put(Minecraft mc, LocalPlayer p, BlockPos target, int slot) {
        if (mc.level.getBlockState(target).is(Blocks.LADDER) || !Place.canReplace(mc.level, target)) return false;
        if (!mc.level.getFluidState(target).isEmpty()) return false;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos wall = target.relative(dir);
            Direction face = dir.getOpposite();
            if (!mc.level.getBlockState(wall).isFaceSturdy(mc.level, wall, face)) continue;
            hand.select(p, slot);
            Vec3 at = Vec3.atCenterOf(wall).add(face.getStepX() * 0.5, 0, face.getStepZ() * 0.5);
            InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(at, face, wall, false));
            if (r instanceof InteractionResult.Success) {
                p.swing(InteractionHand.MAIN_HAND);
                return true;
            }
        }
        return false;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
    }
}
