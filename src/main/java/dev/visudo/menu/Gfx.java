package dev.visudo.menu;

/** The only drawing API the menu uses. Coordinates are design units. */
public interface Gfx {
    /** Baseline offset below the visual centre of a line, as a fraction of the text size (centres between cap and x height). */
    double BASELINE = 0.31;

    void layer(int layer);

    void round(double x, double y, double w, double h, double r, int argb);

    void stroke(double x, double y, double w, double h, double r, double t, int argb);

    /** Rounded rectangle with a vertical colour gradient. */
    void gradient(double x, double y, double w, double h, double r, int top, int bottom);

    /** Limits drawing to a rectangle until {@link #unclip()}. */
    void clip(double x, double y, double w, double h);

    void unclip();

    void text(String s, double x, double centerY, double size, int argb, boolean bold);

    double width(String s, double size, boolean bold);

    void icon(int id, double x, double y, double size, int argb);

    void logo(double x, double y, double size);

    /** The dim layer over the whole screen (vertical gradient). Renderers may draw it themselves, outside the menu picture. */
    default void scrim(double w, double h, int top, int bottom) {
        gradient(0, 0, w, h, 0, top, bottom);
    }

    default void rect(double x, double y, double w, double h, int argb) {
        round(x, y, w, h, 0, argb);
    }

    /** A soft shadow made of a few expanding translucent layers. */
    default void shadow(double x, double y, double w, double h, double r, double spread, int argb) {
        int layers = 8;
        int a = argb >>> 24;
        for (int i = layers; i >= 1; i--) {
            double e = spread * i / layers;
            double f = 1.0 - (double) (i - 1) / layers;
            int alpha = (int) Math.round(a * f * f * f / 2.6);
            round(x - e, y - e + spread * 0.35, w + 2 * e, h + 2 * e, r + e, (alpha << 24) | (argb & 0xFFFFFF));
        }
    }
}
