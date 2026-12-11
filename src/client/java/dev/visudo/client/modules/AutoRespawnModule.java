package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;

/** Presses "Respawn" by itself when the death screen opens. */
public final class AutoRespawnModule extends Module {
    public AutoRespawnModule() {
        super("auto-respawn", "O'lganda o'zi qayta tug'iladi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen instanceof DeathScreen) {
            mc.player.respawn();
            mc.setScreen(null);
        }
    }
}
