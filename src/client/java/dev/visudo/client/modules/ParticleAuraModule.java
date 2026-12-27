package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;

/** A ring of particles that circles the player. Only this client sees it. */
public final class ParticleAuraModule extends Module {
    private final ChoiceSetting style = add(new ChoiceSetting("style", "Zarracha turi.", "notes", "notes", "hearts", "flame", "stars"));
    private double angle;

    public ParticleAuraModule() {
        super("particle-aura", "Atrofingizda aylanuvchi zarrachalar halqasi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        angle += 0.25;
        SimpleParticleType type = switch (style.get()) {
            case "hearts" -> ParticleTypes.HEART;
            case "flame" -> ParticleTypes.FLAME;
            case "stars" -> ParticleTypes.END_ROD;
            default -> ParticleTypes.NOTE;
        };
        for (int i = 0; i < 2; i++) {
            double a = angle + i * Math.PI;
            mc.level.addParticle(type, p.getX() + Math.cos(a) * 1.2, p.getY() + 0.2, p.getZ() + Math.sin(a) * 1.2, 0, 0, 0);
        }
    }
}
