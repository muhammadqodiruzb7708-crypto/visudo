package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Breaks ripe crops nearby and plants empty farmland with seeds from the hotbar. */
public final class AutoFarmModule extends Module {
    private int wait;

    public AutoFarmModule() {
        super("auto-farm", "Pishgan ekinni yig'ib, qayta ekadi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null || mc.gameMode == null || mc.screen != null || p.isUsingItem()) return;
        BlockPos feet = p.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
            if (p.getEyePosition().distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 16) continue;
            BlockState state = mc.level.getBlockState(pos);
            if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
                mc.gameMode.startDestroyBlock(pos.immutable(), Direction.UP);
                wait = 4;
                return;
            }
            if (state.isAir() && mc.level.getBlockState(pos.below()).is(Blocks.FARMLAND) && plant(mc, p, pos.immutable())) {
                wait = 4;
                return;
            }
        }
    }

    private static boolean plant(Minecraft mc, LocalPlayer p, BlockPos pos) {
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.WHEAT_SEEDS) || s.is(Items.CARROT) || s.is(Items.POTATO) || s.is(Items.BEETROOT_SEEDS)) {
                int old = p.getInventory().getSelectedSlot();
                p.getInventory().setSelectedSlot(i);
                Vec3 hit = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, pos.below(), false));
                p.getInventory().setSelectedSlot(old);
                return true;
            }
        }
        return false;
    }
}
