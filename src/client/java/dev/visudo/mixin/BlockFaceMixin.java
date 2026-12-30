package dev.visudo.mixin;

import dev.visudo.client.XrayFilter;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** X-ray: blocks outside the chosen set get no faces, the chosen ones get all of theirs. */
@Mixin(Block.class)
public abstract class BlockFaceMixin {
    @Inject(method = "shouldRenderFace", at = @At("HEAD"), cancellable = true)
    private static void visudo$xray(BlockState state, BlockState neighbor, Direction face, CallbackInfoReturnable<Boolean> cir) {
        Set<Block> visible = XrayFilter.visible;
        if (visible != null) cir.setReturnValue(visible.contains(state.getBlock()));
    }
}
