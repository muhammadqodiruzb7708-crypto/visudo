package dev.visudo.menu;

import java.util.List;

/** A small glass card with rows of "label  value" for the game screen. Same look as the menu. Minecraft-free. */
public final class HudCard {
    public record Row(String label, String value, int color) {
    }

    private static final double PAD = 10, ROW_H = 19, TITLE_H = 24, TEXT = 13, GAP = 14, MIN_W = 120;

    private HudCard() {
    }

    /** Karta foni: mavzu ranglari, o'yin ekranining o'z quyuqligi va burchagi bilan. */
    static Gfx panel(Gfx g0, Theme th, double x, double y, double w, double h, double r) {
        Theme.Look k = Theme.look();
        Gfx g = new Styled(g0, k.hudRound(), k.hudShadow() ? k.hudOpacity() : 0);
        g.gradient(x, y, w, h, r, Theme.alpha(th.panelTop, k.hudOpacity()), Theme.alpha(th.panelBottom, k.hudOpacity()));
        g.stroke(x, y, w, h, r, 1, Theme.alpha(th.rim, Math.min(1, 0.25 + k.hudOpacity())));
        return g;
    }

    /** Karta foni shaffof bo'lsa, yozuv o'yin manzarasi ustida ham o'qilishi uchun oq bo'ladi. */
    static int ink(Theme th, int color) {
        return th.light && Theme.look().hudOpacity() < 0.45 ? 0xFFFFFFFF : color;
    }

    /** Holat ranglari (yashil, sariq, qizil) qora fonga mo'ljallangan: yorug' mavzuda to'qroq qilinadi. */
    static int status(Theme th, int color) {
        return th.light && Theme.look().hudOpacity() >= 0.45 ? Theme.readable(color, th.panelTop, 4.2, 0xFF000000) : color;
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
        Theme th = Theme.now();
        panel(g, th, x, y, w, h, 12);
        double cy = y + PAD;
        if (title != null) {
            g.text(title, x + PAD, cy + TITLE_H / 2 - 3, TEXT, ink(th, th.accentText), true);
            g.rect(x + PAD, cy + TITLE_H - 6, w - 2 * PAD, 1, th.line);
            cy += TITLE_H;
        }
        for (Row r : rows) {
            double mid = cy + ROW_H / 2 - 1.5;
            g.text(r.label(), x + PAD, mid, TEXT, ink(th, th.dim), false);
            g.text(r.value(), x + w - PAD - g.width(r.value(), TEXT, true), mid, TEXT, r.color() == 0 ? ink(th, th.strong) : status(th, r.color()), true);
            cy += ROW_H;
        }
    }

    /** The small "logo + name" badge (the watermark). Width and height in design units. */
    public static double[] measureBadge(Gfx g, String text) {
        return new double[] {Math.ceil(8 + 20 + 8 + g.width(text, 15, true) + 12), 28};
    }

    public static void drawBadge(Gfx g, double x, double y, double[] size, String text) {
        Theme th = Theme.now();
        panel(g, th, x, y, size[0], size[1], 14);
        g.logo(x + 8, y + 4, 20);
        g.text(text, x + 36, y + size[1] / 2 - 0.5, 15, ink(th, th.strong), true);
    }
}
