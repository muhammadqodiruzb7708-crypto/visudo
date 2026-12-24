package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Opens a closed wooden door right in front of you while you walk towards it. Sneak to leave it shut. */
public final class AutoDoorModule extends Module {
    private int wait;

    public AutoDoorModule() {
        super("auto-door", "Oldingizdagi yog'och eshikni o'zi ochadi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait > 0) wait--;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || wait > 0) return;
        if (p.isShiftKeyDown() || !mc.options.keyUp.isDown()) return;
        BlockPos pos = p.blockPosition().relative(p.getDirection());
        BlockState state = mc.level.getBlockState(pos);
        if (!state.is(BlockTags.WOODEN_DOORS) || state.getValue(BlockStateProperties.OPEN)) return;
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos), p.getDirection().getOpposite(), pos, false);
        mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit);
        p.swing(InteractionHand.MAIN_HAND);
        wait = 10;
    }
}
