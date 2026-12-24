package dev.visudo.menu;

import java.util.List;

/** The menu settings: layout, animation, language, background picture and colours. */
final class StylePanel extends Panel {
    private static final int[] PRESETS = {0x7468FF, 0x4F8CFF, 0x5EE0A8, 0xFF5C7A, 0xFFB02E, 0x34B8E8, 0x202028, 0xFFFFFF};
    private static final String[] LAYOUTS = {"Ustunlar", "Yon panel", "Plitkalar"};
    private static final String[] ANIMS = {"Siljish", "Tushish", "Paydo bo'lish", "Kattalashish", "Yo'q"};
    private static final String[] LANGS = {"O'zbekcha", "English", "Русский"};

    private final Style style;
    private final Runnable replay, close;
    private Style.Part part = Style.Part.ACCENT;
    private int preset;
    private double x, y, w;

    StylePanel(Style style, Runnable replay, Runnable close) {
        this.style = style;
        this.replay = replay;
        this.close = close;
    }

    private void row(Gfx g, String name, String value, Runnable next) {
        button(g, x, y, w, 40, name, CARD, () -> {
            next.run();
            style.save();
        });
        g.text(value, x + w * 0.55, y + 20, 14, TEXT, true);
        y += 46;
    }

    private void channel(Gfx g, String name, int shift) {
        int value = (style.colour(part) >> shift) & 255;
        g.round(x, y, w, 40, 10, CARD);
        g.text(name, x + 12, y + 20, 14, TEXT, false);
        button(g, x + w * 0.55, y + 4, 44, 32, "-", BG, () -> set(shift, value - 15));
        g.text(Integer.toString(value), x + w * 0.55 + 56, y + 20, 14, TEXT, true);
        button(g, x + w * 0.55 + 100, y + 4, 44, 32, "+", BG, () -> set(shift, value + 15));
        y += 46;
    }

    private void set(int shift, int value) {
        int v = Math.max(0, Math.min(255, value));
        style.colour(part, (style.colour(part) & ~(255 << shift)) | (v << shift));
        style.save();
    }

    @Override
    void paint(Gfx g, double width, double height) {
        w = Math.min(520, width - 24);
        x = (width - w) / 2;
        g.round(x - 8, 8, w + 16, height - 16, 14, BG);
        g.text("Sozlamalar", x + 4, 30, 18, TEXT, true);
        button(g, x + w - 110, 14, 110, 34, "Yopish", ON, close);
        double listY = 56, listH = height - listY - 14;
        list(g, x, listY, w, listH, 11 * 46);
        y = listY - scroll;
        row(g, "Ko'rinish", LAYOUTS[style.layout.ordinal()], () -> {
            style.layout = Style.Layout.values()[(style.layout.ordinal() + 1) % 3];
            replay.run();
        });
        row(g, "Animatsiya", ANIMS[style.anim.ordinal()], () -> {
            style.anim = Style.Anim.values()[(style.anim.ordinal() + 1) % Style.Anim.values().length];
            replay.run();
        });
        row(g, "Til", LANGS[style.lang.ordinal()], () -> style.lang = Style.Lang.values()[(style.lang.ordinal() + 1) % 3]);
        row(g, "Fon rasmi", style.background.isEmpty() ? "Yo'q" : style.background, () -> {
            List<String> all = style.backgrounds();
            style.background = all.get((all.indexOf(style.background) + 1) % all.size());
        });
        row(g, "Rang qismi", part.label, () -> part = Style.Part.values()[(part.ordinal() + 1) % Style.Part.values().length]);
        row(g, "Tayyor rang", "#" + String.format("%06X", style.colour(part)), () -> style.colour(part, PRESETS[preset++ % PRESETS.length]));
        g.round(x + w - 46, y - 40, 30, 30, 8, 0xFF000000 | style.colour(part));
        channel(g, "R", 16);
        channel(g, "G", 8);
        channel(g, "B", 0);
        row(g, "Standart ranglar", "", style::resetColours);
        endList(g, height);
    }
}
