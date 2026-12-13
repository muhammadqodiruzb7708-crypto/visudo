package dev.visudo.menu;

/** W A S D and space keys that light up while pressed. Minecraft-free. */
public final class HudKeys {
    public static final double WIDTH = 98, HEIGHT = 90;
    private static final double KEY = 30, GAP = 4, SPACE_H = 22;
    private static final int TOP = 0xE61D1C33, BOT = 0xE612111F, RIM = 0x2CFFFFFF, ON_TOP = 0xFF8F86FF, ON_BOT = 0xFF5A4FE0;
    private static final int TEXT = 0xFFEFEFF7, TEXT_ON = 0xFFFFFFFF;

    private HudKeys() {
    }

    private static void key(Gfx g, double x, double y, double w, double h, String label, boolean down, double size) {
        if (down) g.gradient(x, y, w, h, 8, ON_TOP, ON_BOT);
        else g.gradient(x, y, w, h, 8, TOP, BOT);
        g.stroke(x, y, w, h, 8, 1, down ? 0x55FFFFFF : RIM);
        g.text(label, x + (w - g.width(label, size, true)) / 2, y + h / 2 - 0.5, size, down ? TEXT_ON : TEXT, true);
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
