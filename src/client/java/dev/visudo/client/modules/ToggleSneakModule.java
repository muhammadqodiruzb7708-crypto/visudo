package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;

/** Keeps the sneak key held, so that you do not have to. */
public final class ToggleSneakModule extends Module {
    public ToggleSneakModule() {
        super("toggle-sneak", "Shift tugmasini doim bosilgan holda ushlab turadi.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null) mc.options.keyShift.setDown(true);
    }

    @Override
    protected void onDisable() {
        Minecraft.getInstance().options.keyShift.setDown(false);
    }
}
