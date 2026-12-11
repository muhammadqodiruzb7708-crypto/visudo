package dev.visudo.menu;

/** The only drawing API the menu uses. Coordinates are design units. */
public interface Gfx {
    void layer(int layer);

    void round(double x, double y, double w, double h, double r, int argb);

    void stroke(double x, double y, double w, double h, double r, double t, int argb);

    void text(String s, double x, double centerY, double size, int argb, boolean bold);

    double width(String s, double size, boolean bold);

    void icon(int id, double x, double y, double size, int argb);

    void logo(double x, double y, double size);

    default void rect(double x, double y, double w, double h, int argb) {
        round(x, y, w, h, 0, argb);
    }
}
