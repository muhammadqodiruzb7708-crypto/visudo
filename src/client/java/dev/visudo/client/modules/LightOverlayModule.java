package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;

/** Shows a small flame on nearby floor blocks with no block light, where monsters can appear. Only you see it. */
public final class LightOverlayModule extends Module {
    private final IntSetting radius = add(new IntSetting("radius", "Atrofdagi necha blok tekshiriladi.", 8, 2, 16));
    private int wait;

    public LightOverlayModule() {
        super("light-overlay", "Monstr paydo bo'lishi mumkin bo'lgan qorong'i bloklarni belgilaydi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || wait-- > 0) return;
        wait = 10;
        Level level = mc.level;
        int r = radius.get();
        BlockPos center = p.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -3, -r), center.offset(r, 3, r))) {
            BlockPos below = pos.below();
            if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)
                && level.getBrightness(LightLayer.BLOCK, pos) == 0) {
                level.addParticle(ParticleTypes.SMALL_FLAME, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 0, 0, 0);
            }
        }
    }
}
