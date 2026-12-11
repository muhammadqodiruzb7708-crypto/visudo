package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;

/** Shows the visudo logo and name in the corner of the screen. The drawing is done by the HUD element. */
public final class WatermarkModule extends Module {
    public WatermarkModule() {
        super("watermark", "Ekran burchagida visudo logosi va nomini ko'rsatadi.", Category.MISC);
    }
}
