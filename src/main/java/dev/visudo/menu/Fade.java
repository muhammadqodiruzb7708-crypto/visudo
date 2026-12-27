package dev.visudo.menu;

/** Draws through another Gfx with an opacity and a vertical offset (open animation). Forwards every method. */
final class Fade implements Gfx {
    private final Gfx g;
    private final double alpha, dy;

    Fade(Gfx g, double alpha, double dy) {
        this.g = g;
        this.alpha = Math.max(0, Math.min(1, alpha));
        this.dy = dy;
    }

    private int a(int argb) {
        int al = (int) Math.round((argb >>> 24) * alpha);
        return (al << 24) | (argb & 0xFFFFFF);
    }

    @Override
    public void scrim(double w, double h, int[] stops) {
        g.scrim(w, h, stops);
    }

    @Override
    public void shadow(double x, double y, double w, double h, double r, double spread, int argb) {
        g.shadow(x, y + dy, w, h, r, spread, a(argb));
    }

    @Override
    public void layer(int layer) {
        g.layer(layer);
    }

    @Override
    public void round(double x, double y, double w, double h, double r, int argb) {
        g.round(x, y + dy, w, h, r, a(argb));
    }

    @Override
    public void stroke(double x, double y, double w, double h, double r, double t, int argb) {
        g.stroke(x, y + dy, w, h, r, t, a(argb));
    }

    @Override
    public void gradient(double x, double y, double w, double h, double r, int top, int bottom) {
        g.gradient(x, y + dy, w, h, r, a(top), a(bottom));
    }

    @Override
    public void gradient(double x, double y, double w, double h, double r, int[] stops) {
        int[] s = new int[stops.length];
        for (int i = 0; i < s.length; i++) s[i] = a(stops[i]);
        g.gradient(x, y + dy, w, h, r, s);
    }

    @Override
    public void clip(double x, double y, double w, double h) {
        g.clip(x, y + dy, w, h);
    }

    @Override
    public void unclip() {
        g.unclip();
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        g.text(s, x, centerY + dy, size, a(argb), bold);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        return g.width(s, size, bold);
    }

    @Override
    public void icon(int id, double x, double y, double size, int argb) {
        g.icon(id, x, y + dy, size, a(argb));
    }

    @Override
    public void logo(double x, double y, double size) {
        g.logo(x, y + dy, size);
    }
}
