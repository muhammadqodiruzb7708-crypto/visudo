package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

/** Bursts extra particles when the creature under the crosshair gets hurt while attack is held. */
public final class HitEffectsModule extends Module {
    private LivingEntity last;
    private int hurt;

    public HitEffectsModule() {
        super("hit-effects", "Zarba tekkanda chiroyli zarrachalar sochadi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            last = null;
            return;
        }
        if (mc.options.keyAttack.isDown() && mc.hitResult instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity t && t != last) {
            last = t;
            hurt = 0;
        }
        if (last == null) return;
        if (last.hurtTime > hurt) {
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8;
                mc.level.addParticle(ParticleTypes.ENCHANTED_HIT, last.getX(), last.getY() + last.getBbHeight() / 2, last.getZ(),
                    Math.cos(a) * 0.5, 0.2, Math.sin(a) * 0.5);
            }
        }
        hurt = last.hurtTime;
        if (!last.isAlive()) last = null;
    }
}
