package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Raises the height of blocks the player walks up without jumping. */
public final class StepModule extends Module {
    private static final double VANILLA = 0.6;
    private final DoubleSetting height = add(new DoubleSetting("height", "Qadam balandligi (blok).", 1.0, 0.6, 2.5));

    public StepModule() {
        super("step", "Blokka sakramasdan chiqib ketadi.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        AttributeInstance a = p.getAttribute(Attributes.STEP_HEIGHT);
        if (a != null && a.getBaseValue() != height.get()) a.setBaseValue(height.get());
    }

    @Override
    protected void onDisable() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        AttributeInstance a = p.getAttribute(Attributes.STEP_HEIGHT);
        if (a != null) a.setBaseValue(VANILLA);
    }
}
