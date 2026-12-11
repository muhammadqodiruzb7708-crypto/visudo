package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;

/** Holds the forward key down so the player keeps walking. */
public final class AutoWalkModule extends Module {
    public AutoWalkModule() {
        super("auto-walk", "Oldinga o'zi yuradi.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.screen == null) mc.options.keyUp.setDown(true);
    }

    @Override
    protected void onDisable() {
        Minecraft.getInstance().options.keyUp.setDown(false);
    }
}
