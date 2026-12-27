package dev.visudo.menu;

/** Shakl sozlamalarini hamma chizmaga qo'llaydi: burchak yumaloqligi va soya kuchi. Doira va tabletkalar o'z shaklida qoladi. */
final class Styled implements Gfx {
    private final Gfx g;
    private final double round, shadow;

    Styled(Gfx g, double round, double shadow) {
        this.g = g;
        this.round = round;
        this.shadow = shadow;
    }

    private double r(double w, double h, double r) {
        double half = Math.min(w, h) / 2;
        if (r >= half - 0.75 && half <= 13) return r; // tugmacha, belgi, tutqich
        return Math.min(half, r * round);
    }

    @Override
    public void scrim(double w, double h, int[] stops) {
        g.scrim(w, h, stops);
    }

    @Override
    public void layer(int layer) {
        g.layer(layer);
    }

    @Override
    public void round(double x, double y, double w, double h, double r, int argb) {
        g.round(x, y, w, h, r(w, h, r), argb);
    }

    @Override
    public void stroke(double x, double y, double w, double h, double r, double t, int argb) {
        g.stroke(x, y, w, h, r(w, h, r), t, argb);
    }

    @Override
    public void gradient(double x, double y, double w, double h, double r, int top, int bottom) {
        g.gradient(x, y, w, h, r(w, h, r), top, bottom);
    }

    @Override
    public void gradient(double x, double y, double w, double h, double r, int[] stops) {
        g.gradient(x, y, w, h, r(w, h, r), stops);
    }

    @Override
    public void shadow(double x, double y, double w, double h, double r, double spread, int argb) {
        if (shadow > 0.01) g.shadow(x, y, w, h, r(w, h, r), spread * Math.min(2, 0.5 + shadow / 2), Theme.alpha(argb | 0xFF000000, Math.min(1, (argb >>> 24) / 255.0 * shadow)));
    }

    @Override
    public void clip(double x, double y, double w, double h) {
        g.clip(x, y, w, h);
    }

    @Override
    public void unclip() {
        g.unclip();
    }

    @Override
    public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
        g.text(s, x, centerY, size, argb, bold);
    }

    @Override
    public double width(String s, double size, boolean bold) {
        return g.width(s, size, bold);
    }

    @Override
    public void icon(int id, double x, double y, double size, int argb) {
        g.icon(id, x, y, size, argb);
    }

    @Override
    public void logo(double x, double y, double size) {
        g.logo(x, y, size);
    }
}
