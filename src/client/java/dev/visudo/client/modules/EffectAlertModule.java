package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;

/** Warns ten seconds before an active effect runs out. */
public final class EffectAlertModule extends Module {
    public EffectAlertModule() {
        super("effect-alert", "Effekt tugashiga 10 soniya qolganda ogohlantiradi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        for (MobEffectInstance e : p.getActiveEffects()) {
            if (e.getDuration() == 200) {
                p.displayClientMessage(Component.literal("10 soniyadan keyin tugaydi: " + e.getEffect().value().getDisplayName().getString()), true);
            }
        }
    }
}
