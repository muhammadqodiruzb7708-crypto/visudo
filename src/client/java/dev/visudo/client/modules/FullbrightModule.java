package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Keeps a hidden, endless night vision effect on the player so dark places are fully lit. */
public final class FullbrightModule extends Module {
    private boolean added;

    public FullbrightModule() {
        super("fullbright", "Qorong'ida ham hamma narsa ravshan ko'rinadi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        MobEffectInstance current = p.getEffect(MobEffects.NIGHT_VISION);
        boolean ours = current != null && current.getDuration() == MobEffectInstance.INFINITE_DURATION;
        if (current == null || (!ours && current.getDuration() < 400)) {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, false, false, false));
            added = true;
        }
    }

    @Override
    protected void onDisable() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (added && p != null) p.removeEffect(MobEffects.NIGHT_VISION);
        added = false;
    }
}
