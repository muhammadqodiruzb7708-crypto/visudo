package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Names the nearest one-block hole walled and floored with obsidian or bedrock, above the hotbar. */
public final class SafeHoleModule extends Module {
    private int wait;

    public SafeHoleModule() {
        super("safe-hole", "Yaqindagi xavfsiz chuqur koordinatasini ko'rsatadi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null) return;
        wait = 20;
        BlockPos feet = p.blockPosition();
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-6, -3, -6), feet.offset(6, 2, 6))) {
            if (hole(mc.level, pos) && (best == null || pos.distSqr(feet) < best.distSqr(feet))) best = pos.immutable();
        }
        if (best != null) {
            String text = best.equals(feet) ? "Xavfsiz chuqurdasiz" : "Xavfsiz chuqur: " + best.getX() + " " + best.getY() + " " + best.getZ();
            p.displayClientMessage(Component.literal(text), true);
        }
    }

    private static boolean hole(Level level, BlockPos pos) {
        if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir() || !hard(level, pos.below())) return false;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (!hard(level, pos.relative(d))) return false;
        }
        return true;
    }

    private static boolean hard(Level level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.is(Blocks.OBSIDIAN) || s.is(Blocks.BEDROCK);
    }
}
