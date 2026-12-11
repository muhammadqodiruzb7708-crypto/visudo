package dev.visudo.client.gui;

import dev.visudo.menu.Gfx;
import dev.visudo.menu.Shapes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Draws the menu with Minecraft's GuiGraphics. One design unit is {@code unit} device pixels, so shapes are drawn
 * in device pixels (the pose is scaled down by the GUI scale while drawing).
 */
final class McGfx implements Gfx {
    /** Minecraft's font is about 9 px tall; the menu was designed for a 1.0 em font. */
    private static final double FONT_EM = 9.5;

    private final GuiGraphics g;
    private final Font font;
    private final double unit;
    private final List<Runnable> overlay = new ArrayList<>();
    private final Shapes.Sink sink;
    private int layer;

    McGfx(GuiGraphics g, Font font, double unit) {
        this.g = g;
        this.font = font;
        this.unit = unit;
        this.sink = (x, y, w, h, argb) -> run(() -> g.fill(x, y, x + w, y + h, argb));
    }

    private void run(Runnable r) {
        if (layer == 0) r.run();
        else overlay.add(r);
    }

    /** Draws everything that was asked for on layer 1 (tooltips). */
    void flush() {
        layer = 0;
        for (Runnable r : overlay) r.run();
        overlay.clear();
    }

    @Override
    public void layer(int layer) {
        this.layer = layer;
    }

    @Override
    public void round(double x, double y, double w, double h, double r, int argb) {
        Shapes.fill(sink, x * unit, y * unit, w * unit, h * unit, r * unit, argb);
    }

    @Override
    public void stroke(double x, double y, double w, double h, double r, double t, int argb) {
        Shapes.ring(sink, x * unit, y * unit, w * unit, h * unit, r * unit, t * unit, argb);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        return font.width(s) * size / FONT_EM + (bold ? 0.6 : 0);
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        float scale = (float) (size * unit / FONT_EM);
        float px = Math.round(x * unit);
        float py = Math.round(centerY * unit - 9 * scale / 2);
        run(() -> {
            drawString(s, px, py, scale, argb);
            if (bold) drawString(s, px + Math.max(1f, (float) (0.6 * unit)), py, scale, argb);
        });
    }

    private void drawString(String s, float px, float py, float scale, int argb) {
        g.pose().pushMatrix();
        g.pose().translate(px, py);
        g.pose().scale(scale, scale);
        g.drawString(font, s, 0, 0, argb, false);
        g.pose().popMatrix();
    }

    @Override
    public void icon(int id, double x, double y, double size, int argb) {
        double cx = x + size / 2, cy = y + size / 2;
        switch (id) {
            case 6 -> { // sliders
                double lw = size * 0.8, lh = Math.max(1, size * 0.1), lx = x + size * 0.1;
                for (int i = 0; i < 3; i++) {
                    double ly = y + size * (0.2 + 0.3 * i);
                    round(lx, ly - lh / 2, lw, lh, lh / 2, argb);
                    double kx = lx + lw * (i == 1 ? 0.7 : 0.3);
                    round(kx - size * 0.11, ly - size * 0.11, size * 0.22, size * 0.22, size * 0.11, argb);
                }
            }
            case 7 -> { // star
                String s = "★";
                text(s, cx - width(s, size, false) / 2, cy, size * 1.1, argb, false);
            }
            default -> { // category: a ring with the first letter inside
                String letter = switch (id) {
                    case 0 -> "C";
                    case 1 -> "P";
                    case 2 -> "M";
                    case 3 -> "R";
                    case 4 -> "W";
                    case 8 -> "A";
                    default -> "·";
                };
                stroke(x, y, size, size, size / 2, Math.max(1, size * 0.09), argb);
                text(letter, cx - width(letter, size * 0.62, true) / 2, cy, size * 0.62, argb, true);
            }
        }
    }

    /** Pre-scaled logo textures (circle crop); the smallest one that is at least as big as the target is used. */
    private static final int[] LOGO_SIZES = {32, 48, 64, 96, 128};
    private static final Identifier[] LOGO_IDS = new Identifier[LOGO_SIZES.length];
    private static final Boolean[] LOGO_FOUND = new Boolean[LOGO_SIZES.length];

    private static int logoIndex(int devicePx) {
        for (int i = 0; i < LOGO_SIZES.length; i++) {
            if (LOGO_SIZES[i] >= devicePx) return i;
        }
        return LOGO_SIZES.length - 1;
    }

    private static boolean logoFound(int i) {
        if (LOGO_FOUND[i] == null) {
            LOGO_IDS[i] = Identifier.fromNamespaceAndPath("visudo", "textures/gui/logo_" + LOGO_SIZES[i] + ".png");
            LOGO_FOUND[i] = Minecraft.getInstance().getResourceManager().getResource(LOGO_IDS[i]).isPresent();
        }
        return LOGO_FOUND[i];
    }

    @Override
    public void logo(double x, double y, double size) {
        int d = (int) Math.round(size * unit);
        int i = logoIndex(d);
        if (!logoFound(i)) {
            // no texture in the jar: simple drawn mark
            round(x, y, size, size, size / 2, 0xFF3A32C8);
            round(x + size * 0.22, y + size * 0.22, size * 0.56, size * 0.56, size * 0.28, 0xFF7468FF);
            stroke(x + size * 0.06, y + size * 0.3, size * 0.88, size * 0.4, size * 0.2, Math.max(1, size * 0.06), 0xFFC9C3FF);
            return;
        }
        int px = (int) Math.round(x * unit), py = (int) Math.round(y * unit), tex = LOGO_SIZES[i];
        Identifier id = LOGO_IDS[i];
        round(x, y, size, size, size / 2, 0xFF17143A);
        run(() -> g.blit(RenderPipelines.GUI_TEXTURED, id, px, py, 0f, 0f, d, d, tex, tex, tex, tex));
        stroke(x - 0.5, y - 0.5, size + 1, size + 1, (size + 1) / 2, 1.6, 0xFF8F86FF);
    }
}
