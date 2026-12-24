package dev.visudo.menu;

/** Draws through another {@link Gfx} with the user's colours, language and opening animation. */
public final class ThemedGfx implements Gfx {
    private final Gfx g;
    private final Style style;
    private final double w, h, p;

    /** {@code progress} runs from 0 (just opened) to 1 (settled). */
    public ThemedGfx(Gfx g, Style style, double w, double h, double progress) {
        this.g = g;
        this.style = style;
        this.w = w;
        this.h = h;
        double t = Math.max(0, Math.min(1, progress));
        this.p = style.anim == Style.Anim.NONE ? 1 : 1 - (1 - t) * (1 - t) * (1 - t);
    }

    private double scale() {
        return style.anim == Style.Anim.ZOOM ? 0.85 + 0.15 * p : 1;
    }

    private double x(double v) {
        double moved = style.anim == Style.Anim.SLIDE ? v - (1 - p) * 120 : v;
        return w / 2 + (moved - w / 2) * scale();
    }

    private double y(double v) {
        double moved = style.anim == Style.Anim.DROP ? v - (1 - p) * 120 : v;
        return h / 2 + (moved - h / 2) * scale();
    }

    private int c(int argb) {
        int m = style.map(argb);
        if (p >= 1) return m;
        return ((int) ((m >>> 24) * p) << 24) | (m & 0xFFFFFF);
    }

    @Override
    public void layer(int layer) {
        g.layer(layer);
    }

    @Override
    public void round(double x, double y, double rw, double rh, double r, int argb) {
        g.round(x(x), y(y), rw * scale(), rh * scale(), r, c(argb));
    }

    @Override
    public void stroke(double x, double y, double rw, double rh, double r, double t, int argb) {
        g.stroke(x(x), y(y), rw * scale(), rh * scale(), r, t, c(argb));
    }

    @Override
    public void gradient(double x, double y, double rw, double rh, double r, int top, int bottom) {
        g.gradient(x(x), y(y), rw * scale(), rh * scale(), r, c(top), c(bottom));
    }

    @Override
    public void clip(double x, double y, double rw, double rh) {
        g.clip(x(x), y(y), rw * scale(), rh * scale());
    }

    @Override
    public void unclip() {
        g.unclip();
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        g.text(style.tr(s), x(x), y(centerY), size * scale(), c(argb), bold);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        return g.width(style.tr(s), size, bold);
    }

    @Override
    public void icon(int id, double x, double y, double size, int argb) {
        g.icon(id, x(x), y(y), size * scale(), c(argb));
    }

    @Override
    public void logo(double x, double y, double size) {
        g.logo(x(x), y(y), size * scale());
    }

    @Override
    public void scrim(double sw, double sh, int top, int bottom) {
        int t = style.map(top), b = style.map(bottom);
        if (!style.background.isEmpty()) { // let the picture show through
            t = (t & 0xFFFFFF) | 0x50000000;
            b = (b & 0xFFFFFF) | 0x70000000;
        }
        g.scrim(sw, sh, t, b);
    }
}
