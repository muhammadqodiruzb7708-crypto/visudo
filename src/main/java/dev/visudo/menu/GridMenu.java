package dev.visudo.menu;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The sidebar layout (categories on the left, cards) and the tile layout (categories on top, big tiles). */
final class GridMenu extends Panel {
    private final Model model;
    private final Style style;
    private int category;
    private Model.Mod open;
    String query = "";

    GridMenu(Model model, Style style) {
        this.model = model;
        this.style = style;
    }

    /** Leaves the module settings or clears the search. False when there was nothing to leave. */
    boolean back() {
        if (open == null && query.isEmpty()) return false;
        if (open != null) open = null;
        else query = "";
        scroll = 0;
        return true;
    }

    private List<Model.Mod> shown() {
        List<Model.Cat> cats = model.categories();
        List<Model.Mod> out = new ArrayList<>();
        if (query.isEmpty()) {
            if (!cats.isEmpty()) out.addAll(cats.get(Math.min(category, cats.size() - 1)).modules());
            return out;
        }
        String q = query.toLowerCase(Locale.ROOT);
        for (Model.Cat c : cats) {
            for (Model.Mod m : c.modules()) {
                if ((m.id() + " " + m.title()).toLowerCase(Locale.ROOT).contains(q)) out.add(m);
            }
        }
        return out;
    }

    private void pick(int i) {
        category = i;
        open = null;
        query = "";
        scroll = 0;
    }

    @Override
    void paint(Gfx g, double w, double h) {
        boolean tiles = style.layout == Style.Layout.TILES;
        List<Model.Cat> cats = model.categories();
        double left = tiles ? 12 : 178, topY;
        if (tiles) {
            double step = (w - 24) / Math.max(1, cats.size());
            for (int i = 0; i < cats.size(); i++) {
                int index = i;
                button(g, 12 + i * step, 12, step - 6, 40, cats.get(i).name(), i == category && query.isEmpty() ? ON : CARD, () -> pick(index));
            }
            topY = 62;
        } else {
            g.round(8, 8, 162, h - 16, 14, BG);
            g.text("visudo", 22, 30, 18, TEXT, true);
            double step = Math.min(48, (h - 70) / Math.max(1, cats.size()));
            for (int i = 0; i < cats.size(); i++) {
                int index = i;
                button(g, 16, 52 + i * step, 146, step - 5, cats.get(i).name(), i == category && query.isEmpty() ? ON : CARD, () -> pick(index));
            }
            topY = 12;
        }
        double areaW = w - left - 12;
        g.round(left, topY, areaW, 34, 10, BG);
        g.text(query.isEmpty() ? "Qidirish" : query, left + 12, topY + 17, 14, query.isEmpty() ? DIM : TEXT, false);
        double y0 = topY + 42, viewH = h - y0 - 58;
        if (open != null) {
            options(g, left, y0, areaW, viewH, h);
            return;
        }
        List<Model.Mod> mods = shown();
        int columns = Math.max(1, (int) (areaW / (tiles ? 170 : 240)));
        double cw = (areaW - (columns - 1) * 8) / columns, ch = tiles ? 92 : 56;
        list(g, left, y0, areaW, viewH, (mods.size() + columns - 1) / columns * (ch + 8));
        for (int i = 0; i < mods.size(); i++) {
            Model.Mod m = mods.get(i);
            double x = left + i % columns * (cw + 8), y = y0 + i / columns * (ch + 8) - scroll;
            if (y > y0 + viewH || y + ch < y0) continue;
            button(g, x, y, cw, ch, "", m.active() ? ON : CARD, m::toggle);
            g.text(m.title(), x + 12, y + (tiles ? ch - 34 : 19), 14, TEXT, true);
            g.text(m.active() ? "Yoqilgan" : "O'chiq", x + 12, y + (tiles ? ch - 14 : 39), 12, m.active() ? TEXT : DIM, false);
            button(g, x + cw - 44, y + 6, 38, 38, "", BG, () -> {
                open = m;
                scroll = 0;
            });
            g.icon(Icons.SLIDERS, x + cw - 34, y + 16, 18, TEXT);
        }
        endList(g, h);
    }

    private void options(Gfx g, double x, double y0, double w, double viewH, double h) {
        Model.Mod m = open;
        List<Model.Opt> opts = new ArrayList<>();
        for (Model.Opt o : m.options()) if (o.visible()) opts.add(o);
        button(g, x, y0, 100, 36, "Orqaga", CARD, this::back);
        g.text(m.title(), x + 114, y0 + 18, 15, TEXT, true);
        button(g, x + w - 200, y0, 200, 36, "", CARD, () -> m.startBind(false));
        g.text("Tugma", x + w - 188, y0 + 18, 14, DIM, false);
        g.text(model.binding() ? "..." : m.bindText(), x + w - 100, y0 + 18, 14, TEXT, true);
        double listY = y0 + 44, listH = viewH - 44;
        list(g, x, listY, w, listH, opts.size() * 46);
        for (int i = 0; i < opts.size(); i++) {
            Model.Opt o = opts.get(i);
            double y = listY + i * 46 - scroll;
            if (y > listY + listH || y + 40 < listY) continue;
            g.round(x, y, w, 40, 10, CARD);
            g.text(o.title(), x + 12, y + 20, 14, TEXT, false);
            double right = x + w - 8;
            if (o.kind() == Model.Kind.BOOL) {
                button(g, right - 110, y + 4, 110, 32, o.bool() ? "Yoqilgan" : "O'chiq", o.bool() ? ON : BG, o::flip);
            } else if (o.kind() == Model.Kind.CHOICE) {
                button(g, right - 170, y + 4, 170, 32, o.value(), BG, () -> o.cycle(1));
            } else if (o.kind() == Model.Kind.NUMBER) {
                button(g, right - 170, y + 4, 40, 32, "-", BG, () -> change(o, -1));
                g.text(MenuCore.format(o.number(), o.decimals()), right - 110, y + 20, 14, TEXT, true);
                button(g, right - 40, y + 4, 40, 32, "+", BG, () -> change(o, 1));
            } else {
                g.text(o.value(), right - 170, y + 20, 13, DIM, false);
            }
        }
        endList(g, h);
    }

    private static void change(Model.Opt o, int direction) {
        double step = o.step() > 0 ? o.step() : (o.max() - o.min()) / 20;
        o.setNumber(Math.max(o.min(), Math.min(o.max(), o.number() + direction * step)));
    }
}
