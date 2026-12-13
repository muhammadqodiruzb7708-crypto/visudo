package dev.visudo.client.modules;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** What the block-breaking modules share: reach, what may be broken, and one honest dig step. */
final class Breaking {
    private Breaking() {
    }

    /** How far the player can reach a block, with a small margin so the server never refuses the dig. */
    static double reach(LocalPlayer p) {
        return Math.max(1.0, p.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE) - 0.4);
    }

    /** Squared distance from the player's eyes to the middle of a block. */
    static double distSq(LocalPlayer p, BlockPos pos) {
        Vec3 eye = p.getEyePosition();
        double dx = pos.getX() + 0.5 - eye.x, dy = pos.getY() + 0.5 - eye.y, dz = pos.getZ() + 0.5 - eye.z;
        return dx * dx + dy * dy + dz * dz;
    }

    /** True for a block that can be dug: not air, not a liquid and not unbreakable (bedrock, barriers). */
    static boolean breakable(ClientLevel level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (st.isAir() || st.getBlock() instanceof LiquidBlock) return false;
        return st.getDestroySpeed(level, pos) >= 0f;
    }

    /** One dig step, as if the player held the attack button on that block. Returns false when the game refused. */
    static boolean dig(Minecraft mc, BlockPos pos) {
        if (mc.gameMode == null || mc.player == null) return false;
        boolean ok = mc.gameMode.continueDestroyBlock(pos, Direction.UP);
        if (ok) mc.player.swing(InteractionHand.MAIN_HAND);
        return ok;
    }
}
