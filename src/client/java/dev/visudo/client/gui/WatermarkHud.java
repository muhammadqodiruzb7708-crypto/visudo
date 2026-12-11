package dev.visudo.client.gui;

import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/** Small "logo + visudo" tag in the top-left corner of the game screen, shown while the watermark module is on. */
public final class WatermarkHud {
    private static final int X = 4, Y = 4, HEIGHT = 16, LOGO = 12;
    private static final int BACK = 0xB0100E24, RIM = 0xCC7468FF;

    private WatermarkHud() {
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Module m = Modules.get("watermark");
        Minecraft mc = Minecraft.getInstance();
        if (m == null || !m.isEnabled() || mc.options.hideGui) return;
        Font font = mc.font;
        int devicePx = (int) Math.ceil(LOGO * mc.getWindow().getGuiScale());
        boolean logo = Logo.available(devicePx);
        String text = "visudo";
        int textX = X + (logo ? LOGO + 6 : 5);
        int w = textX - X + font.width(text) + 6;
        // rows do not overlap, so the translucent back colour is the same everywhere; the top row is the accent rim
        g.fill(X + 1, Y, X + w - 1, Y + 1, RIM);
        g.fill(X, Y + 1, X + w, Y + HEIGHT - 1, BACK);
        g.fill(X + 1, Y + HEIGHT - 1, X + w - 1, Y + HEIGHT, BACK);
        if (logo) Logo.draw(g, X + 3, Y + (HEIGHT - LOGO) / 2, LOGO, devicePx);
        g.drawString(font, text, textX, Y + (HEIGHT - 8) / 2 + 1, 0xFFE8E4FF, true);
    }
}
