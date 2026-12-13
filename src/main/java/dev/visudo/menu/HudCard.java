package dev.visudo.menu;

import java.util.List;

/** A small glass card with rows of "label  value" for the game screen. Same look as the menu. Minecraft-free. */
public final class HudCard {
    public record Row(String label, String value, int color) {
    }

    private static final int PANEL_TOP = 0xF41D1C33, PANEL_BOT = 0xF412111F, RIM = 0x2CFFFFFF, LINE = 0x1AFFFFFF;
    private static final int MUTED = 0xFF9A9AB2, WHITE = 0xFFFFFFFF, ACCENT_LIGHT = 0xFFB9B2FF;
    private static final double PAD = 10, ROW_H = 19, TITLE_H = 24, TEXT = 13, GAP = 14, MIN_W = 120;

    private HudCard() {
    }

    /** Width and height in design units. */
    public static double[] measure(Gfx g, String title, List<Row> rows) {
        double lw = 0, vw = 0;
        for (Row r : rows) {
            lw = Math.max(lw, g.width(r.label(), TEXT, false));
            vw = Math.max(vw, g.width(r.value(), TEXT, true));
        }
        double w = 2 * PAD + lw + GAP + vw;
        if (title != null) w = Math.max(w, 2 * PAD + g.width(title, TEXT, true));
        w = Math.max(w, MIN_W);
        double h = 2 * PAD + (title != null ? TITLE_H : 0) + rows.size() * ROW_H - 3;
        return new double[] {Math.ceil(w), Math.ceil(h)};
    }

    /** Draws the card with its top-left corner at (x, y). {@code size} comes from {@link #measure}. */
    public static void draw(Gfx g, double x, double y, double[] size, String title, List<Row> rows) {
        double w = size[0], h = size[1];
        g.gradient(x, y, w, h, 12, PANEL_TOP, PANEL_BOT);
        g.stroke(x, y, w, h, 12, 1, RIM);
        double cy = y + PAD;
        if (title != null) {
            g.text(title, x + PAD, cy + TITLE_H / 2 - 3, TEXT, ACCENT_LIGHT, true);
            g.rect(x + PAD, cy + TITLE_H - 6, w - 2 * PAD, 1, LINE);
            cy += TITLE_H;
        }
        for (Row r : rows) {
            double mid = cy + ROW_H / 2 - 1.5;
            g.text(r.label(), x + PAD, mid, TEXT, MUTED, false);
            g.text(r.value(), x + w - PAD - g.width(r.value(), TEXT, true), mid, TEXT, r.color() == 0 ? WHITE : r.color(), true);
            cy += ROW_H;
        }
    }

    /** The small "logo + name" badge (the watermark). Width and height in design units. */
    public static double[] measureBadge(Gfx g, String text) {
        return new double[] {Math.ceil(8 + 20 + 8 + g.width(text, 15, true) + 12), 28};
    }

    public static void drawBadge(Gfx g, double x, double y, double[] size, String text) {
        g.gradient(x, y, size[0], size[1], 14, PANEL_TOP, PANEL_BOT);
        g.stroke(x, y, size[0], size[1], 14, 1, RIM);
        g.logo(x + 8, y + 4, 20);
        g.text(text, x + 36, y + size[1] / 2 - 0.5, 15, WHITE, true);
    }
}
