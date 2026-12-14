package dev.visudo.menu;

import java.util.ArrayList;
import java.util.List;

/** Draws the menu into a {@link Canvas}. Minecraft-free: text and the logo come from small interfaces the game fills in. */
public final class CanvasGfx implements Gfx {
    /** A rendered string: coverage bytes, size, the baseline row inside it and the pen position column. */
    public static final class Mask {
        public final byte[] a;
        public final int w, h, baseline, left;

        public Mask(byte[] a, int w, int h, int baseline, int left) {
            this.a = a;
            this.w = w;
            this.h = h;
            this.baseline = baseline;
            this.left = left;
        }
    }

    public interface Text {
        /** Width in device pixels of the string at the given em size in device pixels. */
        double width(String s, double px, boolean bold);

        /** The rendered string, or null when it cannot be drawn. */
        Mask mask(String s, double px, boolean bold);
    }

    public interface LogoSource {
        /** The logo scaled to d x d straight-ARGB pixels, or null when there is none. */
        int[] pixels(int d);
    }

    private final Canvas canvas;
    private final Text text;
    private final LogoSource logo;
    private final double unit;
    private final List<Runnable> overlay = new ArrayList<>();
    private int layer;
    private int scrimTop, scrimBottom;

    public CanvasGfx(Canvas canvas, Text text, LogoSource logo, double unit) {
        this.canvas = canvas;
        this.text = text;
        this.logo = logo;
        this.unit = unit;
        this.sink = (x, y, w, h, argb) -> {
            if (this.layer == 0) canvas.quad(x, y, w, h, argb);
            else overlay.add(() -> canvas.quad(x, y, w, h, argb));
        };
    }

    private void run(Runnable r) {
        if (layer == 0) r.run();
        else overlay.add(r);
    }

    /** A Shapes sink that respects the layer (tooltips are drawn last). */
    private final Shapes.Sink sink;

    /** Draws everything that was asked for on layer 1 (tooltips). Call once after the menu has been drawn. */
    public void flush() {
        layer = 0;
        for (Runnable r : overlay) r.run();
        overlay.clear();
        canvas.unclip();
    }

    /** The scrim is not part of the picture: the game draws it (it covers the whole screen). */
    @Override
    public void scrim(double w, double h, int top, int bottom) {
        scrimTop = top;
        scrimBottom = bottom;
    }

    public int scrimTop() {
        return scrimTop;
    }

    public int scrimBottom() {
        return scrimBottom;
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

    /** An anti-aliased line with round ends (design units; thickness in design units). */
    public void line(double x0, double y0, double x1, double y1, double thickness, int argb) {
        run(() -> canvas.line(x0 * unit, y0 * unit, x1 * unit, y1 * unit, thickness * unit, argb));
    }

    @Override
    public void gradient(double x, double y, double w, double h, double r, int top, int bottom) {
        Shapes.gradient(sink, x * unit, y * unit, w * unit, h * unit, r * unit, top, bottom);
    }

    @Override
    public void clip(double x, double y, double w, double h) {
        int x0 = (int) Math.round(x * unit), y0 = (int) Math.round(y * unit);
        int x1 = (int) Math.round((x + w) * unit), y1 = (int) Math.round((y + h) * unit);
        run(() -> canvas.clip(x0, y0, x1, y1));
    }

    @Override
    public void unclip() {
        run(canvas::unclip);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        if (text == null) return s.length() * size * 0.55;
        return text.width(s, size * unit, bold) / unit;
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        if (text == null || s.isEmpty()) return;
        double em = size * unit;
        int px = (int) Math.round(x * unit);
        int by = (int) Math.round(centerY * unit + BASELINE * em);
        run(() -> {
            Mask m = text.mask(s, em, bold);
            if (m != null) canvas.mask(m.a, m.w, m.h, px - m.left, by - m.baseline, argb);
        });
    }

    @Override
    public void icon(int id, double x, double y, double size, int argb) {
        Icons.draw(sink, id, (int) Math.round(x * unit), (int) Math.round(y * unit), (int) Math.round(size * unit), argb);
    }

    @Override
    public void logo(double x, double y, double size) {
        int d = (int) Math.round(size * unit);
        int[] pixels = logo == null || d < 4 ? null : logo.pixels(d);
        if (pixels == null) {
            // no picture available: simple drawn mark
            round(x, y, size, size, size / 2, 0xFF3A32C8);
            round(x + size * 0.22, y + size * 0.22, size * 0.56, size * 0.56, size * 0.28, 0xFF7468FF);
            stroke(x + size * 0.06, y + size * 0.3, size * 0.88, size * 0.4, size * 0.2, Math.max(1, size * 0.06), 0xFFC9C3FF);
            return;
        }
        int px = (int) Math.round(x * unit), py = (int) Math.round(y * unit);
        round(x, y, size, size, size / 2, 0xFF17143A);
        run(() -> canvas.image(pixels, d, d, px, py));
        stroke(x - 0.5, y - 0.5, size + 1, size + 1, (size + 1) / 2, 1.6, 0xFF8F86FF);
    }
}
