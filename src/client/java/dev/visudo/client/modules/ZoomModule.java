package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;

/** Narrows the field of view so far things look closer. The old value comes back when it is switched off. */
public final class ZoomModule extends Module {
    private final IntSetting fov = add(new IntSetting("fov", "Ko'rish burchagi. Kichik son = kuchliroq yaqinlashtirish.", 30, 30, 70));
    private int saved = -1;

    public ZoomModule() {
        super("zoom", "Uzoqdagi narsalarni yaqinlashtiradi.", Category.RENDER);
    }

    /** The saved field of view would be lost if this came back on by itself after a restart. */
    @Override
    public boolean persistEnabled() {
        return false;
    }

    @Override
    protected void onEnable() {
        saved = Minecraft.getInstance().options.fov().get();
        apply();
    }

    @Override
    protected void onTick() {
        apply();
    }

    private void apply() {
        var option = Minecraft.getInstance().options.fov();
        if (option.get() != fov.get()) option.set(fov.get());
    }

    @Override
    protected void onDisable() {
        if (saved > 0) Minecraft.getInstance().options.fov().set(saved);
        saved = -1;
    }
}
