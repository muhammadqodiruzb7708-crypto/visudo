package dev.visudo.menu;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Column menu: layout, drawing and input. All coordinates are design units (1258 x 705 reference). */
public final class MenuCore {
    // ---- colours -------------------------------------------------------------------------
    static final int SCRIM = 0x9E080714, PANEL = 0xF212111B, RIM = 0x24FFFFFF, LINE = 0x1FFFFFFF;
    static final int TEXT = 0xFFECECF2, WHITE = 0xFFFFFFFF, DIM = 0xFFADADBB, OFF_TEXT = 0xFFC4C4D0;
    static final int ACCENT = 0xFF7468FF, ACCENT_SOFT = 0x527468FF, ACCENT_LIGHT = 0xFFB3ABFF, ACCENT_DOT = 0xFFC9C3FF;
    static final int OFF_DOT = 0xFF7A7A88, GEAR = 0xFF9A9AAA, SET_BG = 0xFF201F2D, CTRL = 0xFF1B1A26;
    static final int CTRL_LINE = 0xFF6E6E7C, KEY_BG = 0xFF2A2938, HOVER = 0x14FFFFFF, FILTER_ON = 0xFF5B4FE0;

    // ---- icons ---------------------------------------------------------------------------
    public static final int I_COMBAT = 0, I_PLAYER = 1, I_MOVEMENT = 2, I_RENDER = 3, I_WORLD = 4, I_MISC = 5,
        I_SLIDERS = 6, I_STAR = 7, I_AUTOPILOT = 8;

    // ---- keys (GLFW) ---------------------------------------------------------------------
    public static final int K_ESC = 256, K_ENTER = 257, K_TAB = 258, K_BACKSPACE = 259, K_DELETE = 261,
        K_RIGHT = 262, K_LEFT = 263, K_DOWN = 264, K_UP = 265, K_KP_ENTER = 335, K_F = 70;

    private static final double HEADER_H = 62, COL_HEAD = 44, ROW_H = 33, TOP = 84, BOTTOM = 58, GAP = 1;

    /** Survives closing and reopening the menu. */
    public static final class State {
        final Set<String> folded = new HashSet<>();
        final Map<String, Integer> scroll = new HashMap<>();
        String expanded;
        boolean onlyActive;
        String query = "";
    }

    private enum Type {MODULE, GROUP, OPT, BIND, ALL, EMPTY}

    private static final class Item {
        final Type type;
        final Model.Mod mod;
        final Model.Opt opt;
        final String key;
        final String label;
        final double height;

        Item(Type type, Model.Mod mod, Model.Opt opt, String key, String label, double height) {
            this.type = type;
            this.mod = mod;
            this.opt = opt;
            this.key = key;
            this.label = label;
            this.height = height;
        }

        boolean selectable() {
            return type != Type.GROUP && type != Type.EMPTY;
        }
    }

    private enum Zone {BLOCK, SEARCH, FILTER, TAB, COLUMN_HEAD, MODULE, GEAR, OPT, SLIDER, MINUS, PLUS, BIND, ALL}

    private static final class Hit {
        final double x, y, w, h;
        final Zone zone;
        final int col;
        final Item item;
        final int index;

        Hit(double x, double y, double w, double h, Zone zone, int col, Item item, int index) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.zone = zone;
            this.col = col;
            this.item = item;
            this.index = index;
        }

        boolean has(double px, double py) {
            return px >= x && px < x + w && py >= y && py < y + h;
        }
    }

    private final Model model;
    private final State st;
    private final List<Hit> hits = new ArrayList<>();
    private final List<double[]> columnRects = new ArrayList<>();

    private double width = 1258, height = 705, mouseX = -1, mouseY = -1;
    private boolean searchFocused;
    private boolean keyboard;
    private int selCol = 0;
    private String selKey = "head";

    private Model.Opt dragOpt;
    private double dragX, dragW, dragValue;
    private Model.Mod pendingBind;
    private Model.Mod bindingMod;

    private String hoverKey = "";
    private long hoverSince;

    public MenuCore(Model model, State state) {
        this.model = model;
        this.st = state;
    }

    public boolean searchFocused() {
        return searchFocused;
    }

    // =====================================================================================
    // model helpers
    // =====================================================================================

    private boolean matches(Model.Mod m, String q) {
        if (q.isEmpty()) return true;
        if (m.title().toLowerCase(Locale.ROOT).contains(q) || m.id().toLowerCase(Locale.ROOT).contains(q)) return true;
        for (String a : m.aliases()) {
            if (a.toLowerCase(Locale.ROOT).contains(q)) return true;
        }
        if (q.length() >= 3) {
            for (Model.Opt o : m.options()) {
                if (o.title().toLowerCase(Locale.ROOT).contains(q)) return true;
            }
        }
        return false;
    }

    private boolean folded(Model.Cat c) {
        return st.query.isEmpty() && st.folded.contains(c.name());
    }

    private List<Item> items(Model.Cat cat) {
        String q = st.query.trim().toLowerCase(Locale.ROOT);
        List<Model.Mod> mods = new ArrayList<>();
        for (Model.Mod m : cat.modules()) {
            if (m.favorite()) mods.add(m);
        }
        for (Model.Mod m : cat.modules()) {
            if (!m.favorite()) mods.add(m);
        }

        List<Item> out = new ArrayList<>();
        for (Model.Mod m : mods) {
            if (!matches(m, q) || (st.onlyActive && !m.active())) continue;
            out.add(new Item(Type.MODULE, m, null, m.id(), m.title(), ROW_H));
            if (!m.id().equals(st.expanded)) continue;

            String group = null;
            int i = 0;
            List<Model.Opt> opts = m.options();
            Set<String> groups = new HashSet<>();
            for (Model.Opt o : opts) {
                if (o.visible()) groups.add(o.group());
            }
            for (Model.Opt o : opts) {
                int index = i++;
                if (!o.visible()) continue;
                if (groups.size() > 1 && !o.group().equals(group)) {
                    group = o.group();
                    out.add(new Item(Type.GROUP, m, null, m.id() + "@" + index, group, 20));
                }
                double h = o.kind() == Model.Kind.NUMBER ? 40 : o.kind() == Model.Kind.CHOICE ? 46 : 28;
                out.add(new Item(Type.OPT, m, o, m.id() + "#" + index, o.title(), h));
            }
            out.add(new Item(Type.BIND, m, null, m.id() + "$bind", "", 32));
            out.add(new Item(Type.ALL, m, null, m.id() + "$all", "", 32));
        }
        if (out.isEmpty()) out.add(new Item(Type.EMPTY, null, null, "empty", "Hech narsa topilmadi", ROW_H));
        return out;
    }

    private double listMax() {
        return Math.max(ROW_H, height - TOP - BOTTOM - COL_HEAD - 9);
    }

    private int maxScroll(List<Item> items) {
        double used = 0;
        int i = items.size();
        while (i > 0 && used + items.get(i - 1).height + GAP <= listMax()) {
            used += items.get(i - 1).height + GAP;
            i--;
        }
        return Math.min(i, items.size() - 1);
    }

    private int scrollOf(Model.Cat cat, List<Item> items) {
        int s = st.scroll.getOrDefault(cat.name(), 0);
        s = Math.max(0, Math.min(s, maxScroll(items)));
        st.scroll.put(cat.name(), s);
        return s;
    }

    private int visibleEnd(List<Item> items, int from) {
        double used = 0;
        int i = from;
        while (i < items.size() && used + items.get(i).height + GAP <= listMax()) {
            used += items.get(i).height + GAP;
            i++;
        }
        return i;
    }

    // =====================================================================================
    // drawing
    // =====================================================================================

    public void draw(Gfx g, double w, double h, long timeMs) {
        this.width = w;
        this.height = h;
        hits.clear();
        columnRects.clear();
        if (bindingMod != null && !model.binding()) bindingMod = null;

        g.layer(0);
        g.rect(0, 0, w, h, SCRIM);
        drawHeader(g);
        drawColumns(g);
        drawKeyBar(g);
        drawTooltip(g, timeMs);
    }

    private boolean over(double x, double y, double w, double h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private boolean selected(int col, String key) {
        return keyboard && selCol == col && selKey.equals(key);
    }

    private void focusRing(Gfx g, double x, double y, double w, double h, double r) {
        g.stroke(x, y, w, h, r, 2, ACCENT_LIGHT);
    }

    private static String fit(Gfx g, String s, double max, double size, boolean bold) {
        if (g.width(s, size, bold) <= max) return s;
        int n = s.length();
        while (n > 1 && g.width(s.substring(0, n) + "..", size, bold) > max) n--;
        return s.substring(0, n).trim() + "..";
    }

    private void drawHeader(Gfx g) {
        double x = 16, y = 12, w = width - 32;
        g.round(x, y, w, HEADER_H, 16, PANEL);
        g.stroke(x, y, w, HEADER_H, 16, 1, RIM);
        g.logo(x + 11, y + 11, 40);
        double cy = y + HEADER_H / 2;
        g.text("visudo", x + 61, cy, 20, WHITE, true);

        double right = x + w - 12;
        double filterW = g.width("Faqat yoqilganlar", 13, true) + 28;
        double filterX = right - filterW;

        int active = 0, total = 0;
        for (Model.Cat c : model.categories()) {
            for (Model.Mod m : c.modules()) {
                total++;
                if (m.active()) active++;
            }
        }
        String count = active + " / " + total + " yoqilgan";
        double countW = g.width(count, 13, false);
        double countX = filterX - 14 - countW;

        double tx = x + 61 + g.width("visudo", 20, true) + 16;
        List<String> tabs = model.tabs();
        for (int i = 0; i < tabs.size(); i++) {
            double tw = g.width(tabs.get(i), 13, false) + 18;
            boolean hover = over(tx, y + 15, tw, 32);
            if (hover) g.round(tx, y + 15, tw, 32, 9, HOVER);
            if (selected(-1, "tab:" + i)) focusRing(g, tx, y + 15, tw, 32, 9);
            g.text(tabs.get(i), tx + 9, cy, 13, hover ? WHITE : OFF_TEXT, false);
            hits.add(new Hit(tx, y + 15, tw, 32, Zone.TAB, -1, null, i));
            tx += tw + 2;
        }

        double searchRight = countX - 14;
        boolean showCount = searchRight - (tx + 14) >= 150;
        if (!showCount) searchRight = filterX - 12;
        double searchW = Math.max(90, Math.min(280, searchRight - (tx + 14)));
        double searchX = searchRight - searchW;
        g.round(searchX, y + 11, searchW, 40, 11, CTRL);
        g.stroke(searchX, y + 11, searchW, 40, 11, 1, searchFocused ? ACCENT_LIGHT : CTRL_LINE);
        if (searchFocused || selected(-1, "search")) focusRing(g, searchX, y + 11, searchW, 40, 11);
        if (st.query.isEmpty() && !searchFocused) {
            g.text(fit(g, "Modul qidirish", searchW - 28, 14, false), searchX + 14, cy, 14, DIM, false);
        } else {
            String q = st.query;
            while (q.length() > 1 && g.width(q, 14, false) > searchW - 32) q = q.substring(1);
            g.text(q, searchX + 14, cy, 14, TEXT, false);
            if (searchFocused) g.rect(searchX + 15 + g.width(q, 14, false), cy - 9, 1.5, 18, ACCENT_LIGHT);
        }
        hits.add(new Hit(searchX, y + 11, searchW, 40, Zone.SEARCH, -1, null, 0));

        if (showCount) g.text(count, countX, cy, 13, DIM, false);

        g.round(filterX, y + 11, filterW, 40, 11, st.onlyActive ? FILTER_ON : CTRL);
        g.stroke(filterX, y + 11, filterW, 40, 11, 1, CTRL_LINE);
        if (selected(-1, "filter")) focusRing(g, filterX, y + 11, filterW, 40, 11);
        g.text("Faqat yoqilganlar", filterX + 14, cy, 13, WHITE, true);
        hits.add(new Hit(filterX, y + 11, filterW, 40, Zone.FILTER, -1, null, 0));
    }

    private static int iconFor(String category) {
        switch (category) {
            case "Combat":
                return I_COMBAT;
            case "Player":
                return I_PLAYER;
            case "Movement":
                return I_MOVEMENT;
            case "Render":
                return I_RENDER;
            case "World":
                return I_WORLD;
            case "Autopilot":
                return I_AUTOPILOT;
            default:
                return I_MISC;
        }
    }

    private void drawColumns(Gfx g) {
        List<Model.Cat> cats = model.categories();
        int n = cats.size();
        if (n == 0) return;
        double gap = 10;
        double colW = Math.min(236, (width - 32 - (n - 1) * gap) / n);
        double x = (width - (n * colW + (n - 1) * gap)) / 2;

        for (int c = 0; c < n; c++, x += colW + gap) {
            Model.Cat cat = cats.get(c);
            List<Item> items = items(cat);
            boolean open = !folded(cat);
            int from = scrollOf(cat, items);
            int to = open ? visibleEnd(items, from) : from;

            double listH = 0;
            for (int i = from; i < to; i++) listH += items.get(i).height + GAP;
            boolean scrolls = open && (from > 0 || to < items.size());
            if (scrolls) listH = listMax();
            double panelH = COL_HEAD + (open ? listH + 8 : 0);

            g.round(x, TOP, colW, panelH, 14, PANEL);
            g.stroke(x, TOP, colW, panelH, 14, 1, RIM);
            hits.add(new Hit(x, TOP, colW, panelH, Zone.BLOCK, c, null, 0));
            columnRects.add(new double[]{x, TOP, colW, panelH});

            // header
            int on = 0;
            for (Model.Mod m : cat.modules()) {
                if (m.active()) on++;
            }
            double cy = TOP + COL_HEAD / 2;
            if (over(x, TOP, colW, COL_HEAD)) g.round(x + 4, TOP + 4, colW - 8, COL_HEAD - 8, 9, HOVER);
            g.icon(iconFor(cat.name()), x + 12, cy - 8.5, 17, ACCENT_LIGHT);
            g.text(cat.name(), x + 38, cy, 14, WHITE, true);
            String cnt = on + "/" + cat.modules().size();
            g.text(cnt, x + colW - 12 - g.width(cnt, 12, false), cy, 12, DIM, false);
            if (selected(c, "head")) focusRing(g, x + 3, TOP + 3, colW - 6, COL_HEAD - 6, 10);
            hits.add(new Hit(x, TOP, colW, COL_HEAD, Zone.COLUMN_HEAD, c, null, 0));
            if (!open) continue;
            g.rect(x + 1, TOP + COL_HEAD - 1, colW - 2, 1, LINE);

            // settings background
            double iy = TOP + COL_HEAD + 4;
            double blockStart = -1;
            for (int i = from; i <= to; i++) {
                boolean inBlock = i < to && items.get(i).type != Type.MODULE && items.get(i).type != Type.EMPTY;
                if (inBlock && blockStart < 0) blockStart = iy;
                if (!inBlock && blockStart >= 0) {
                    g.round(x + 4, blockStart, colW - 8, iy - blockStart - GAP, 9, SET_BG);
                    blockStart = -1;
                }
                if (i < to) iy += items.get(i).height + GAP;
            }

            iy = TOP + COL_HEAD + 4;
            double rowW = colW - 8 - (scrolls ? 6 : 0);
            for (int i = from; i < to; i++) {
                Item it = items.get(i);
                drawItem(g, c, it, x + 4, iy, rowW);
                iy += it.height + GAP;
            }

            if (scrolls) {
                double trackY = TOP + COL_HEAD + 5, trackH = listH - 4;
                double thumbH = Math.max(24, trackH * (to - from) / items.size());
                double t = maxScroll(items) == 0 ? 0 : (double) from / maxScroll(items);
                g.round(x + colW - 7, trackY + (trackH - thumbH) * t, 4, thumbH, 2, CTRL_LINE);
            }
        }
    }

    private void drawItem(Gfx g, int col, Item it, double x, double y, double w) {
        double h = it.height, cy = y + h / 2;
        switch (it.type) {
            case MODULE: {
                Model.Mod m = it.mod;
                boolean on = m.active();
                boolean open = m.id().equals(st.expanded);
                if (on) g.round(x, y, w, h, 9, ACCENT_SOFT);
                if (over(x, y, w, h)) g.round(x, y, w, h, 9, HOVER);
                if (on) g.round(x + 9, cy - 3.5, 7, 7, 3.5, ACCENT_DOT);
                else g.stroke(x + 9, cy - 3.5, 7, 7, 3.5, 1, OFF_DOT);
                double nameMax = w - 24 - 30 - (m.favorite() ? 12 : 0);
                String name = fit(g, m.title(), nameMax, 13, on);
                g.text(name, x + 24, cy, 13, on ? WHITE : OFF_TEXT, on);
                if (m.favorite()) g.icon(I_STAR, x + 27 + g.width(name, 13, on), cy - 5, 10, ACCENT_LIGHT);
                if (over(x + w - 30, y, 30, h)) g.round(x + w - 29, y + 3, 28, h - 6, 7, HOVER);
                g.icon(I_SLIDERS, x + w - 22.5, cy - 7.5, 15, open ? WHITE : GEAR);
                if (selected(col, it.key)) focusRing(g, x, y, w, h, 9);
                hits.add(new Hit(x, y, w - 30, h, Zone.MODULE, col, it, 0));
                hits.add(new Hit(x + w - 30, y, 30, h, Zone.GEAR, col, it, 0));
                break;
            }
            case GROUP:
                g.text(fit(g, it.label, w - 18, 11, true), x + 9, cy + 1, 11, ACCENT_LIGHT, true);
                break;
            case OPT:
                drawOption(g, col, it, x, y, w);
                break;
            case BIND: {
                boolean waiting = bindingMod != null && bindingMod.id().equals(it.mod.id());
                button(g, x + 6, y + 2, w - 12, h - 4, waiting ? "Tugmani bosing.." : "Tugma: " + it.mod.bindText(), waiting);
                if (selected(col, it.key)) focusRing(g, x + 6, y + 2, w - 12, h - 4, 8);
                hits.add(new Hit(x + 6, y + 2, w - 12, h - 4, Zone.BIND, col, it, 0));
                break;
            }
            case ALL:
                button(g, x + 6, y + 2, w - 12, h - 4, "Barcha sozlamalar", false);
                if (selected(col, it.key)) focusRing(g, x + 6, y + 2, w - 12, h - 4, 8);
                hits.add(new Hit(x + 6, y + 2, w - 12, h - 4, Zone.ALL, col, it, 0));
                break;
            case EMPTY:
                g.text(fit(g, it.label, w - 12, 12, false), x + 8, cy, 12, DIM, false);
                break;
        }
    }

    private void button(Gfx g, double x, double y, double w, double h, String label, boolean lit) {
        g.round(x, y, w, h, 8, lit ? FILTER_ON : CTRL);
        if (over(x, y, w, h)) g.round(x, y, w, h, 8, HOVER);
        g.stroke(x, y, w, h, 8, 1, CTRL_LINE);
        String s = fit(g, label, w - 12, 12, false);
        g.text(s, x + (w - g.width(s, 12, false)) / 2, y + h / 2, 12, TEXT, false);
    }

    private void drawOption(Gfx g, int col, Item it, double x, double y, double w) {
        Model.Opt o = it.opt;
        double h = it.height;
        double left = x + 9, inner = w - 18;
        if (over(x, y, w, h)) g.round(x + 2, y, w - 4, h, 7, HOVER);
        hits.add(new Hit(x, y, w, h, Zone.OPT, col, it, 0));
        switch (o.kind()) {
            case BOOL: {
                double cy = y + h / 2;
                g.text(fit(g, o.title(), inner - 34, 12, false), left, cy, 12, TEXT, false);
                double sx = left + inner - 28;
                if (o.bool()) {
                    g.round(sx, cy - 8, 28, 16, 8, ACCENT);
                    g.round(sx + 14, cy - 6, 12, 12, 6, WHITE);
                } else {
                    g.stroke(sx, cy - 8, 28, 16, 8, 1, CTRL_LINE);
                    g.round(sx + 3, cy - 5, 10, 10, 5, GEAR);
                }
                break;
            }
            case NUMBER: {
                double v = dragOpt == o ? dragValue : o.number();
                String value = format(v, o.decimals());
                double vw = g.width(value, 12, true);
                g.text(fit(g, o.title(), inner - vw - 8, 12, false), left, y + 12, 12, TEXT, false);
                g.text(value, left + inner - vw, y + 12, 12, WHITE, true);
                if (o.slider() && o.max() > o.min()) {
                    double t = Math.max(0, Math.min(1, (v - o.min()) / (o.max() - o.min())));
                    double ty = y + 28;
                    g.round(left, ty - 2, inner, 4, 2, CTRL_LINE);
                    g.round(left, ty - 2, Math.max(4, inner * t), 4, 2, ACCENT);
                    g.round(left + (inner - 12) * t, ty - 6, 12, 12, 6, ACCENT_DOT);
                    hits.add(new Hit(left - 3, y + 19, inner + 6, h - 19, Zone.SLIDER, col, it, 0));
                } else {
                    double bw = (inner - 6) / 2;
                    button(g, left, y + 21, bw, 17, "-", false);
                    button(g, left + bw + 6, y + 21, bw, 17, "+", false);
                    hits.add(new Hit(left, y + 21, bw, 17, Zone.MINUS, col, it, 0));
                    hits.add(new Hit(left + bw + 6, y + 21, bw, 17, Zone.PLUS, col, it, 0));
                }
                break;
            }
            case CHOICE: {
                g.text(fit(g, o.title(), inner, 12, false), left, y + 11, 12, TEXT, false);
                g.round(left, y + 21, inner, 22, 7, CTRL);
                g.stroke(left, y + 21, inner, 22, 7, 1, CTRL_LINE);
                g.text("<", left + 8, y + 32, 12, DIM, false);
                g.text(">", left + inner - 8 - g.width(">", 12, false), y + 32, 12, DIM, false);
                String s = fit(g, o.value(), inner - 36, 12, false);
                g.text(s, left + (inner - g.width(s, 12, false)) / 2, y + 32, 12, TEXT, false);
                break;
            }
            default: {
                double cy = y + h / 2;
                g.text(fit(g, o.title(), inner - 16, 12, false), left, cy, 12, TEXT, false);
                g.text(">", left + inner - g.width(">", 12, true), cy, 12, DIM, true);
                break;
            }
        }
        if (selected(col, it.key)) focusRing(g, x + 2, y, w - 4, h, 7);
    }

    static String format(double v, int decimals) {
        String s = new BigDecimal(v).setScale(Math.max(0, decimals), RoundingMode.HALF_UP).toPlainString();
        if (s.indexOf('.') >= 0) {
            s = s.replaceAll("0+$", "");
            if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        }
        return s.equals("-0") ? "0" : s;
    }

    private List<String[]> hints() {
        List<String[]> h = new ArrayList<>();
        if (bindingMod != null) {
            h.add(new String[]{"Tugma", "yangi bind"});
            h.add(new String[]{"Esc", "Bindni o'chirish"});
            return h;
        }
        if (searchFocused) {
            h.add(new String[]{"Yozing", "Qidiruv"});
            h.add(new String[]{"Strelkalar", "Harakat"});
            h.add(new String[]{"Enter", "Yoqish"});
            h.add(new String[]{"Esc", "Tozalash"});
            return h;
        }
        if (selected(selCol, selKey) && selKey.indexOf('#') >= 0) {
            h.add(new String[]{"Chap / O'ng", "Qiymat"});
            h.add(new String[]{"Enter", "Tanlash"});
            h.add(new String[]{"Delete", "Tiklash"});
            h.add(new String[]{"Tab", "Yopish"});
            return h;
        }
        h.add(new String[]{"Chap tugma", "Yoqish"});
        h.add(new String[]{"O'ng tugma", "Sozlamalar"});
        h.add(new String[]{"Strelkalar", "Harakat"});
        h.add(new String[]{"Enter", "Yoqish"});
        h.add(new String[]{"Tab", "Sozlamalar"});
        h.add(new String[]{"/", "Qidirish"});
        h.add(new String[]{"Esc", "Yopish"});
        return h;
    }

    private void drawKeyBar(Gfx g) {
        List<String[]> hints = hints();
        double total;
        while (true) {
            total = 14;
            for (String[] k : hints) total += g.width(k[0], 12, true) + 14 + 7 + g.width(k[1], 12, false) + 18;
            if (total <= width - 32 || hints.size() <= 2) break;
            hints.remove(hints.size() - 2);
        }
        total -= 4;
        double x = (width - total) / 2, y = height - 45;
        g.round(x, y, total, 34, 14, PANEL);
        g.stroke(x, y, total, 34, 14, 1, RIM);
        double cx = x + 12, cy = y + 17;
        for (String[] k : hints) {
            double kw = g.width(k[0], 12, true) + 14;
            g.round(cx, cy - 10, kw, 20, 6, KEY_BG);
            g.stroke(cx, cy - 10, kw, 20, 6, 1, CTRL_LINE);
            g.text(k[0], cx + 7, cy, 12, TEXT, true);
            cx += kw + 7;
            g.text(k[1], cx, cy, 12, OFF_TEXT, false);
            cx += g.width(k[1], 12, false) + 18;
        }
    }

    private Hit top(double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).has(x, y)) return hits.get(i);
        }
        return null;
    }

    private void drawTooltip(Gfx g, long now) {
        Hit hit = top(mouseX, mouseY);
        String desc = null, key = "";
        if (hit != null && hit.item != null && dragOpt == null) {
            key = hit.item.key;
            if (hit.item.type == Type.MODULE) desc = hit.item.mod.description();
            else if (hit.item.type == Type.OPT) desc = hit.item.opt.title() + ": " + hit.item.opt.description();
        }
        if (!key.equals(hoverKey)) {
            hoverKey = key;
            hoverSince = now;
        }
        if (desc == null || desc.isEmpty() || now - hoverSince < 500) return;

        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : desc.split("\\s+")) {
            if (line.length() > 0 && g.width(line + " " + word, 12, false) > 260) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lines.add(line.toString());
        if (lines.size() > 6) lines = new ArrayList<>(lines.subList(0, 6));
        double w = 0;
        for (String s : lines) w = Math.max(w, g.width(s, 12, false));
        w += 20;
        double h = lines.size() * 17 + 14;
        double x = Math.min(mouseX + 14, width - w - 8);
        double y = mouseY + 18;
        if (y + h > height - 52) y = mouseY - h - 12;
        g.layer(1);
        g.round(x, y, w, h, 9, 0xFF2A2938);
        g.stroke(x, y, w, h, 9, 1, CTRL_LINE);
        for (int i = 0; i < lines.size(); i++) g.text(lines.get(i), x + 10, y + 15 + i * 17, 12, TEXT, false);
        g.layer(0);
    }

    // =====================================================================================
    // mouse
    // =====================================================================================

    public void mouseMoved(double x, double y) {
        if (Math.abs(x - mouseX) > 0.5 || Math.abs(y - mouseY) > 0.5) {
            if (mouseX >= 0) keyboard = false;
        }
        mouseX = x;
        mouseY = y;
        if (dragOpt != null) drag(x);
    }

    private void drag(double x) {
        double t = Math.max(0, Math.min(1, (x - dragX) / dragW));
        double v = dragOpt.min() + t * (dragOpt.max() - dragOpt.min());
        dragValue = snap(dragOpt, v);
        if (!dragOpt.applyOnRelease() && dragValue != dragOpt.number()) dragOpt.setNumber(dragValue);
    }

    private static double snap(Model.Opt o, double v) {
        double step = o.step();
        if (step > 0) v = Math.round(v / step) * step;
        v = new BigDecimal(v).setScale(Math.max(0, o.decimals()), RoundingMode.HALF_UP).doubleValue();
        return Math.max(o.min(), Math.min(o.max(), v));
    }

    private void nudge(Model.Opt o, int direction) {
        double v = o.number() + direction * o.step();
        v = new BigDecimal(v).setScale(Math.max(0, o.decimals()), RoundingMode.HALF_UP).doubleValue();
        o.setNumber(v);
    }

    private void expand(Model.Mod m, int col) {
        st.expanded = m.id().equals(st.expanded) ? null : m.id();
        if (st.expanded == null || col < 0) return;
        // If the settings would open mostly below the column, bring the module to the top.
        Model.Cat cat = model.categories().get(col);
        List<Item> items = items(cat);
        int first = -1, last = -1;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).mod == m) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0) return;
        int s = scrollOf(cat, items);
        double above = 0;
        for (int i = s; i < first; i++) above += items.get(i).height + GAP;
        if (visibleEnd(items, s) <= last && above > listMax() * 0.2) st.scroll.put(cat.name(), first);
    }

    public void mouseDown(double x, double y, int button) {
        mouseX = x;
        mouseY = y;
        keyboard = false;
        if (model.binding()) return;
        Hit hit = top(x, y);
        searchFocused = hit != null && hit.zone == Zone.SEARCH;
        if (hit == null) return;
        if (searchFocused) {
            if (button == 1) st.query = "";
            return;
        }
        Item it = hit.item;
        if (button == 2) {
            if (it != null && it.mod != null) pendingBind = it.mod;
            return;
        }
        if (button != 0 && button != 1) return;

        switch (hit.zone) {
            case FILTER:
                st.onlyActive = !st.onlyActive;
                break;
            case TAB:
                model.openTab(hit.index);
                break;
            case COLUMN_HEAD:
                toggleFold(hit.col);
                break;
            case MODULE:
                select(hit.col, it.key);
                if (button == 0) it.mod.toggle();
                else expand(it.mod, hit.col);
                break;
            case GEAR:
                select(hit.col, it.key);
                expand(it.mod, hit.col);
                break;
            case SLIDER:
                select(hit.col, it.key);
                if (button == 1) {
                    it.opt.reset();
                } else {
                    dragOpt = it.opt;
                    dragX = hit.x + 3;
                    dragW = Math.max(1, hit.w - 6);
                    dragValue = it.opt.number();
                    drag(x);
                }
                break;
            case MINUS:
            case PLUS:
                select(hit.col, it.key);
                if (button == 1) it.opt.reset();
                else nudge(it.opt, hit.zone == Zone.PLUS ? 1 : -1);
                break;
            case OPT:
                select(hit.col, it.key);
                if (it.opt.kind() == Model.Kind.BOOL) {
                    if (button == 0) it.opt.flip();
                    else it.opt.reset();
                } else if (it.opt.kind() == Model.Kind.CHOICE) {
                    boolean back = button == 1 || x < hit.x + 34;
                    it.opt.cycle(back ? -1 : 1);
                } else if (it.opt.kind() == Model.Kind.OTHER) {
                    it.mod.openSettings();
                } else if (button == 1) {
                    it.opt.reset();
                }
                break;
            case BIND:
                select(hit.col, it.key);
                pendingBind = it.mod;
                break;
            case ALL:
                select(hit.col, it.key);
                it.mod.openSettings();
                break;
            default:
                break;
        }
    }

    public void mouseUp(double x, double y, int button) {
        if (dragOpt != null) {
            if (dragOpt.applyOnRelease()) dragOpt.setNumber(dragValue);
            dragOpt = null;
        }
        // Binding starts on release so the click that asked for it is not captured as the bind.
        if (pendingBind != null) {
            bindingMod = pendingBind;
            pendingBind = null;
            bindingMod.startBind(false);
        }
    }

    public void scroll(double x, double y, double amount) {
        mouseX = x;
        mouseY = y;
        if (amount == 0 || dragOpt != null) return;
        List<Model.Cat> cats = model.categories();
        for (int c = 0; c < columnRects.size() && c < cats.size(); c++) {
            double[] r = columnRects.get(c);
            if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) {
                Model.Cat cat = cats.get(c);
                List<Item> items = items(cat);
                int step = amount > 0 ? -2 : 2;
                int s = Math.max(0, Math.min(maxScroll(items), st.scroll.getOrDefault(cat.name(), 0) + step));
                st.scroll.put(cat.name(), s);
                return;
            }
        }
    }

    // =====================================================================================
    // keyboard
    // =====================================================================================

    private void select(int col, String key) {
        selCol = col;
        selKey = key;
    }

    private void toggleFold(int col) {
        String name = model.categories().get(col).name();
        if (!st.folded.remove(name)) st.folded.add(name);
    }

    /** Selectable keys of a column, header first. */
    private List<String> keys(int col) {
        List<String> keys = new ArrayList<>();
        if (col < 0) {
            for (int i = 0; i < model.tabs().size(); i++) keys.add("tab:" + i);
            keys.add("search");
            keys.add("filter");
            return keys;
        }
        Model.Cat cat = model.categories().get(col);
        keys.add("head");
        if (!folded(cat)) {
            for (Item it : items(cat)) {
                if (it.selectable()) keys.add(it.key);
            }
        }
        return keys;
    }

    private Item selectedItem() {
        if (selCol < 0 || selCol >= model.categories().size()) return null;
        for (Item it : items(model.categories().get(selCol))) {
            if (it.selectable() && it.key.equals(selKey)) return it;
        }
        return null;
    }

    private void reveal() {
        if (selCol < 0) return;
        Model.Cat cat = model.categories().get(selCol);
        List<Item> items = items(cat);
        int index = -1;
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).key.equals(selKey)) index = i;
        }
        int s = scrollOf(cat, items);
        if (selKey.equals("head")) s = 0;
        else if (index >= 0) {
            if (index < s) s = index > 0 && items.get(index - 1).type == Type.GROUP ? index - 1 : index;
            while (s < index && visibleEnd(items, s) <= index) s++;
        }
        st.scroll.put(cat.name(), s);
    }

    private void move(int delta) {
        List<String> keys = keys(selCol);
        if (selCol < 0) {
            if (delta > 0) select(0, "head");
            return;
        }
        int i = keys.indexOf(selKey);
        if (i < 0) i = 0;
        else i += delta;
        if (i < 0) {
            select(-1, "search");
            return;
        }
        selKey = keys.get(Math.min(i, keys.size() - 1));
        reveal();
    }

    private void sideways(int delta) {
        if (selCol < 0) {
            List<String> keys = keys(-1);
            int i = Math.max(0, keys.indexOf(selKey));
            selKey = keys.get(Math.floorMod(i + delta, keys.size()));
            return;
        }
        int n = model.categories().size();
        List<String> from = keys(selCol);
        int row = Math.max(0, from.indexOf(selKey));
        selCol = Math.floorMod(selCol + delta, n);
        List<String> to = keys(selCol);
        selKey = to.get(Math.min(row, to.size() - 1));
        reveal();
    }

    private void activate() {
        if (selCol < 0) {
            if (selKey.equals("search")) searchFocused = true;
            else if (selKey.equals("filter")) st.onlyActive = !st.onlyActive;
            else if (selKey.startsWith("tab:")) model.openTab(Integer.parseInt(selKey.substring(4)));
            return;
        }
        if (selKey.equals("head")) {
            toggleFold(selCol);
            return;
        }
        Item it = selectedItem();
        if (it == null) return;
        switch (it.type) {
            case MODULE:
                it.mod.toggle();
                break;
            case OPT:
                if (it.opt.kind() == Model.Kind.BOOL) it.opt.flip();
                else if (it.opt.kind() == Model.Kind.CHOICE) it.opt.cycle(1);
                else if (it.opt.kind() == Model.Kind.OTHER) it.mod.openSettings();
                break;
            case BIND:
                bindingMod = it.mod;
                it.mod.startBind(true);
                break;
            case ALL:
                it.mod.openSettings();
                break;
            default:
                break;
        }
    }

    /** Moves to the first module that matches, used when the selection is not on a visible row. */
    private void selectFirstMatch() {
        List<Model.Cat> cats = model.categories();
        for (int c = 0; c < cats.size(); c++) {
            if (folded(cats.get(c))) continue;
            for (Item it : items(cats.get(c))) {
                if (it.type == Type.MODULE) {
                    select(c, it.key);
                    reveal();
                    return;
                }
            }
        }
    }

    public void key(int key, boolean ctrl) {
        if (model.binding()) return;
        if (ctrl && key == K_F) {
            searchFocused = true;
            return;
        }
        switch (key) {
            case K_ESC:
                if (searchFocused) {
                    if (st.query.isEmpty()) searchFocused = false;
                    else st.query = "";
                } else if (!st.query.isEmpty()) {
                    st.query = "";
                } else if (st.expanded != null) {
                    int cut = Math.max(selKey.indexOf('#'), selKey.indexOf('$'));
                    if (cut > 0) selKey = selKey.substring(0, cut);
                    st.expanded = null;
                } else {
                    model.close();
                }
                return;
            case K_BACKSPACE:
                if (!st.query.isEmpty() && searchFocused) {
                    st.query = ctrl ? "" : st.query.substring(0, st.query.length() - 1);
                }
                return;
            default:
                break;
        }

        if (key == K_UP || key == K_DOWN || key == K_LEFT || key == K_RIGHT || key == K_ENTER || key == K_KP_ENTER
            || key == K_TAB || key == K_DELETE) {
            keyboard = true;
        } else {
            return;
        }

        if (searchFocused) {
            searchFocused = false;
            if (key == K_UP || key == K_LEFT || key == K_RIGHT) {
                select(-1, "search");
                if (key != K_UP) sideways(key == K_LEFT ? -1 : 1);
                return;
            }
            selectFirstMatch();
            if (key == K_DOWN) return;
        }

        Item it = selectedItem();
        switch (key) {
            case K_UP:
                move(-1);
                break;
            case K_DOWN:
                move(1);
                break;
            case K_LEFT:
            case K_RIGHT: {
                int d = key == K_LEFT ? -1 : 1;
                if (it != null && it.type == Type.OPT && it.opt.kind() == Model.Kind.NUMBER) nudge(it.opt, d);
                else if (it != null && it.type == Type.OPT && it.opt.kind() == Model.Kind.CHOICE) it.opt.cycle(d);
                else sideways(d);
                break;
            }
            case K_TAB:
                if (it != null) {
                    if (it.type != Type.MODULE) selKey = it.mod.id();
                    expand(it.mod, selCol);
                    reveal();
                }
                break;
            case K_DELETE:
                if (it != null && it.type == Type.OPT) it.opt.reset();
                break;
            default:
                activate();
                break;
        }
    }

    public void typed(String s) {
        if (model.binding() || s == null || s.isEmpty()) return;
        if (!searchFocused) {
            if (s.equals("/")) searchFocused = true;
            return;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 32 && c != 127 && st.query.length() < 40) st.query += c;
        }
        st.scroll.clear();
    }
}
