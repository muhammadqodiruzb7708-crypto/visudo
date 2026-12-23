package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Draws the expected path of an ender pearl in hand, or of an arrow while the bow is drawn, with particles. */
public final class TrajectoryModule extends Module {
    private int wait;

    public TrajectoryModule() {
        super("trajectory", "Ender pearl yoki o'q qayerga tushishini zarrachalar bilan ko'rsatadi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null || mc.screen != null) return;
        wait = 3;
        ItemStack held = p.getMainHandItem();
        double speed, gravity;
        if (held.is(Items.ENDER_PEARL)) {
            speed = 1.5;
            gravity = 0.03;
        } else if (held.is(Items.BOW) && p.isUsingItem()) {
            double f = p.getTicksUsingItem() / 20.0;
            speed = Math.min((f * f + f * 2) / 3, 1) * 3;
            gravity = 0.05;
        } else {
            return;
        }
        Vec3 pos = p.getEyePosition().add(0, -0.1, 0);
        Vec3 velocity = p.getLookAngle().scale(speed);
        for (int i = 0; i < 100; i++) {
            pos = pos.add(velocity);
            velocity = velocity.scale(0.99).add(0, -gravity, 0);
            BlockPos at = BlockPos.containing(pos);
            if (!mc.level.getBlockState(at).getCollisionShape(mc.level, at).isEmpty()) return;
            if (i > 1) mc.level.addParticle(ParticleTypes.CRIT, pos.x, pos.y, pos.z, 0, 0, 0);
        }
    }
}
