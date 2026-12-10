package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;

/** Holds the sprint key down while the forward key is held. */
public final class SprintModule extends Module {
    public SprintModule() {
        super("sprint", "Oldinga yurganda avtomatik yuguradi.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.options.keyUp.isDown() && !mc.player.isShiftKeyDown()) mc.options.keySprint.setDown(true);
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options != null) mc.options.keySprint.setDown(false);
    }
}
