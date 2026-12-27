package dev.visudo.menu;

/** W A S D and space keys that light up while pressed. Minecraft-free. */
public final class HudKeys {
    public static final double WIDTH = 98, HEIGHT = 90;
    private static final double KEY = 30, GAP = 4, SPACE_H = 22;

    private HudKeys() {
    }

    private static void key(Gfx g, double x, double y, double w, double h, String label, boolean down, double size) {
        Theme th = Theme.now();
        Gfx p = HudCard.panel(g, th, x, y, w, h, 8);
        if (down) {
            p.gradient(x, y, w, h, 8, th.accentHi, th.accentLo);
            p.stroke(x, y, w, h, 8, 1, 0x55FFFFFF);
        }
        g.text(label, x + (w - g.width(label, size, true)) / 2, y + h / 2 - 0.5, size, down ? th.ink(th.accent) : HudCard.ink(th, th.strong), true);
    }

    /** Draws the keys with their top-left corner at (x, y). Order of {@code down}: forward, left, back, right, jump. */
    public static void draw(Gfx g, double x, double y, boolean[] down) {
        key(g, x + KEY + GAP, y, KEY, KEY, "W", down[0], 14);
        key(g, x, y + KEY + GAP, KEY, KEY, "A", down[1], 14);
        key(g, x + KEY + GAP, y + KEY + GAP, KEY, KEY, "S", down[2], 14);
        key(g, x + 2 * (KEY + GAP), y + KEY + GAP, KEY, KEY, "D", down[3], 14);
        key(g, x, y + 2 * (KEY + GAP), WIDTH, SPACE_H, "SPACE", down[4], 11);
    }
}
