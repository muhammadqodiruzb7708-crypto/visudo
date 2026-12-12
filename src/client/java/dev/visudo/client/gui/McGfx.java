package dev.visudo.client.gui;

import dev.visudo.menu.Gfx;
import dev.visudo.menu.Icons;
import dev.visudo.menu.Shapes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Draws the menu with Minecraft's GuiGraphics. One design unit is {@code unit} device pixels, so everything is drawn
 * in device pixels (the pose is scaled down by the GUI scale while drawing).
 */
final class McGfx implements Gfx {
    /** Minecraft's own font is about 9 px tall; used only when the smooth font is missing. */
    private static final double FONT_EM = 9.5;

    private final GuiGraphics g;
    private final Font font;
    private final double unit;
    private final SmoothText smooth;
    private final List<Runnable> overlay = new ArrayList<>();
    private final Shapes.Sink sink;
    private int layer;

    McGfx(GuiGraphics g, Font font, double unit) {
        this.g = g;
        this.font = font;
        this.unit = unit;
        this.smooth = SmoothText.get();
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
    public void gradient(double x, double y, double w, double h, double r, int top, int bottom) {
        Shapes.gradient(sink, x * unit, y * unit, w * unit, h * unit, r * unit, top, bottom);
    }

    @Override
    public void clip(double x, double y, double w, double h) {
        int x0 = (int) Math.round(x * unit), y0 = (int) Math.round(y * unit);
        int x1 = (int) Math.round((x + w) * unit), y1 = (int) Math.round((y + h) * unit);
        run(() -> g.enableScissor(x0, y0, x1, y1));
    }

    @Override
    public void unclip() {
        run(g::disableScissor);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        if (smooth != null) return smooth.width(s, size * unit, bold) / unit;
        return font.width(s) * size / FONT_EM + (bold ? 0.6 : 0);
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        if (smooth != null) {
            int px = (int) Math.round(x * unit);
            double em = size * unit;
            int by = (int) Math.round(centerY * unit + BASELINE * em);
            run(() -> {
                if (!smooth.draw(g, s, px, by, em, bold, argb)) drawVanilla(s, x, centerY, size, argb, bold);
            });
            return;
        }
        drawVanilla(s, x, centerY, size, argb, bold);
    }

    private void drawVanilla(String s, double x, double centerY, double size, int argb, boolean bold) {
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
        Icons.draw(sink, id, (int) Math.round(x * unit), (int) Math.round(y * unit), (int) Math.round(size * unit), argb);
    }

    @Override
    public void logo(double x, double y, double size) {
        int d = (int) Math.round(size * unit);
        if (!Logo.available(d)) {
            // no texture in the jar: simple drawn mark
            round(x, y, size, size, size / 2, 0xFF3A32C8);
            round(x + size * 0.22, y + size * 0.22, size * 0.56, size * 0.56, size * 0.28, 0xFF7468FF);
            stroke(x + size * 0.06, y + size * 0.3, size * 0.88, size * 0.4, size * 0.2, Math.max(1, size * 0.06), 0xFFC9C3FF);
            return;
        }
        int px = (int) Math.round(x * unit), py = (int) Math.round(y * unit);
        round(x, y, size, size, size / 2, 0xFF17143A);
        run(() -> Logo.draw(g, px, py, d, d));
        stroke(x - 0.5, y - 0.5, size + 1, size + 1, (size + 1) / 2, 1.6, 0xFF8F86FF);
    }
}
