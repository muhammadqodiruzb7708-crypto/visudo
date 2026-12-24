package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.LightLayer;

/** Warns when there is no block light where you stand, so monsters can appear there. */
public final class LightAlertModule extends Module {
    private int wait;

    public LightAlertModule() {
        super("light-alert", "Turgan joyingizda mash'ala yorug'ligi bo'lmasa ogohlantiradi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || wait-- > 0) return;
        wait = 60;
        boolean noBlockLight = p.level().getBrightness(LightLayer.BLOCK, p.blockPosition()) == 0;
        boolean noSky = p.level().getBrightness(LightLayer.SKY, p.blockPosition()) == 0;
        if (noBlockLight && noSky) {
            p.displayClientMessage(Component.literal("Bu yer qorong'i: monstrlar paydo bo'lishi mumkin"), true);
        }
    }
}
