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

/**
 * Column menu: layout, drawing and input. Everything is measured in design units; the caller picks how many device
 * pixels one unit is ({@link #unitFor}) and passes the viewport size in units, so the same code serves every screen.
 */
public final class MenuCore {
    // ---- colours -------------------------------------------------------------------------
    static final int SCRIM_TOP = 0xAE0B0A1A, SCRIM_BOT = 0xD0050410;
    static final int PANEL_TOP = 0xF41D1C33, PANEL_BOT = 0xF412111F, RIM = 0x2CFFFFFF, LINE = 0x1AFFFFFF;
    static final int TEXT = 0xFFEFEFF7, WHITE = 0xFFFFFFFF, DIM = 0xFFA6A6BC, OFF_TEXT = 0xFFCDCDDC, MUTED = 0xFF8888A0;
    static final int ACCENT = 0xFF7468FF, ACCENT_HI = 0xFF9C92FF, ACCENT_LO = 0xFF5547E8, ACCENT_LIGHT = 0xFFB9B2FF;
    static final int CTRL = 0xFF181725, CTRL_LINE = 0xFF414057, TRACK = 0xFF2E2D44, SET_BG = 0x66090812;
    static final int KEY_FACE = 0xFF34334A, KEY_EDGE = 0xFF1C1B2B, HOVER = 0x15FFFFFF, SHADOW = 0x99000000;
    static final int ON_TOP = 0x7A7468FF, ON_BOT = 0x4A5A4EE6;

    // ---- icons (see Icons) ---------------------------------------------------------------
    public static final int I_COMBAT = Icons.COMBAT, I_PLAYER = Icons.PLAYER, I_MOVEMENT = Icons.MOVEMENT,
        I_RENDER = Icons.RENDER, I_WORLD = Icons.WORLD, I_MISC = Icons.MISC, I_SLIDERS = Icons.SLIDERS,
        I_STAR = Icons.STAR, I_AUTOPILOT = Icons.AUTOPILOT;

    // ---- keys (GLFW) ---------------------------------------------------------------------
    public static final int K_ESC = 256, K_ENTER = 257, K_TAB = 258, K_BACKSPACE = 259, K_DELETE = 261,
        K_RIGHT = 262, K_LEFT = 263, K_DOWN = 264, K_UP = 265, K_KP_ENTER = 335, K_F = 70;

    // ---- text sizes ----------------------------------------------------------------------
    private static final double S_TITLE = 15, S_BODY = 14, S_OPT = 13, S_SMALL = 12;

    private static final double COL_HEAD = 50, ROW_H = 38, GAP = 2, COL_GAP = 10, COL_MIN = 190, COL_MAX = 252;

    /** Device pixels per design unit for a window of this size. Keeps the text readable on small windows. */
    public static double unitFor(int devW, int devH) {
        double u = Math.min(devW / 1240.0, devH / 640.0);
        return Math.max(0.85, Math.min(4.0, u));
    }

    /** Survives closing and reopening the menu. */
    public static final class State {
        final Set<String> folded = new HashSet<>();
        final Map<String, Double> scroll = new HashMap<>();
        double strip;
        String expanded;
        boolean onlyActive;
        String query = "";

        /** Opens the settings of one module (used by tests). */
        public void expand(String moduleId) {
            expanded = moduleId;
        }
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

    /** The rows of one column with their offsets from the top of the list. */
    private static final class Lay {
        final List<Item> items;
        final double[] top;
        final double total;

        Lay(List<Item> items) {
            this.items = items;
            top = new double[items.size()];
            double y = 0;
            for (int i = 0; i < items.size(); i++) {
                top[i] = y;
                y += items.get(i).height + GAP;
            }
            total = Math.max(0, y - GAP);
        }
    }

    private enum Zone {BLOCK, SEARCH, FILTER, TAB, COLUMN_HEAD, MODULE, GEAR, OPT, SLIDER, MINUS, PLUS, BIND, ALL, STRIP}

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
    private final Map<String, Double> anims = new HashMap<>();

    private double width = 1240, height = 640, mouseX = -1, mouseY = -1;
    private double colTop = 90, listMax = 400, lastColW = COL_MIN, lastGap = COL_GAP, lastMargin = 16, stripMax;
    private boolean stripMode;
    private long lastMs = -1, openMs = -1;
    private double dt;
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
    // small helpers
    // =====================================================================================

    private double anim(String key, double target, double tau) {
        Double cur = anims.get(key);
        if (cur == null) {
            anims.put(key, target);
            return target;
        }
        double v = cur + (target - cur) * (1 - Math.exp(-dt / tau));
        if (Math.abs(v - target) < 0.002) v = target;
        anims.put(key, v);
        return v;
    }

    private static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (a >>> sh) & 255, y = (b >>> sh) & 255;
            out |= ((int) Math.round(x + (y - x) * t) & 255) << sh;
        }
        return out;
    }

    private static int alpha(int argb, double f) {
        int a = (int) Math.round((argb >>> 24) * Math.max(0, Math.min(1, f)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static String fit(Gfx g, String s, double max, double size, boolean bold) {
        if (g.width(s, size, bold) <= max) return s;
        int n = s.length();
        while (n > 1 && g.width(s.substring(0, n) + "..", size, bold) > max) n--;
        return s.substring(0, n).trim() + "..";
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
                    out.add(new Item(Type.GROUP, m, null, m.id() + "@" + index, group, 26));
                }
                double h = o.kind() == Model.Kind.NUMBER ? (o.slider() ? 56 : 62) : o.kind() == Model.Kind.CHOICE ? 64 : 38;
                out.add(new Item(Type.OPT, m, o, m.id() + "#" + index, o.title(), h));
            }
            out.add(new Item(Type.BIND, m, null, m.id() + "$bind", "", 40));
            out.add(new Item(Type.ALL, m, null, m.id() + "$all", "", 42));
        }
        if (out.isEmpty()) out.add(new Item(Type.EMPTY, null, null, "empty", "Hech narsa topilmadi", ROW_H));
        return out;
    }

    private Lay lay(Model.Cat cat) {
        return new Lay(items(cat));
    }

    private double maxScroll(Lay l) {
        return Math.max(0, l.total - listMax);
    }

    private double scrollTarget(Model.Cat cat, Lay l) {
        double s = clamp(st.scroll.getOrDefault(cat.name(), 0.0), 0, maxScroll(l));
        st.scroll.put(cat.name(), s);
        return s;
    }

    // =====================================================================================
    // drawing
    // =====================================================================================

    private double openElapsed;
    private boolean tabsVisible = true;

    public void draw(Gfx g, double w, double h, long timeMs) {
        this.width = w;
        this.height = h;
        if (lastMs < 0) {
            lastMs = timeMs;
            openMs = timeMs;
        }
        dt = clamp((timeMs - lastMs) / 1000.0, 0, 0.1);
        lastMs = timeMs;
        openElapsed = timeMs - openMs;
        hits.clear();
        columnRects.clear();
        if (bindingMod != null && !model.binding()) bindingMod = null;

        boolean compact = w < 780 || h < 470;
        double m = w < 780 ? 10 : 16;
        double headerH = compact ? 54 : 62;
        boolean keyBar = h >= 480;
        tabsVisible = w >= 900;
        colTop = m + headerH + 12;
        double colBottom = h - m - (keyBar ? 44 : 0);
        listMax = Math.max(ROW_H * 2, colBottom - colTop - COL_HEAD - 12);

        g.layer(0);
        g.gradient(0, 0, w, h, 0, SCRIM_TOP, SCRIM_BOT);
        drawColumns(g, m);
        drawHeader(g, m, headerH, compact);
        drawStrip(g, m, colBottom);
        if (keyBar) drawKeyBar(g, m);
        drawTooltip(g, timeMs);
    }

    private double ease(double t) {
        t = clamp(t, 0, 1);
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    private boolean over(double x, double y, double w, double h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private boolean overClip(double x, double y, double w, double h, double c0, double c1) {
        return mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, c0) && mouseY < Math.min(y + h, c1);
    }

    private void hit(double x, double y, double w, double h, Zone zone, int col, Item item, int index, double c0, double c1) {
        double y0 = Math.max(y, c0), y1 = Math.min(y + h, c1);
        if (y1 > y0) hits.add(new Hit(x, y0, w, y1 - y0, zone, col, item, index));
    }

    private boolean selected(int col, String key) {
        return keyboard && selCol == col && selKey.equals(key);
    }

    private void focusRing(Gfx g, double x, double y, double w, double h, double r) {
        g.stroke(x, y, w, h, r, 2, ACCENT_LIGHT);
    }

    private void card(Gfx g, double x, double y, double w, double h, double r, double shadow) {
        if (shadow > 0) g.shadow(x, y, w, h, r, shadow, 0x58000000);
        g.gradient(x, y, w, h, r, PANEL_TOP, PANEL_BOT);
        g.stroke(x, y, w, h, r, 1, RIM);
    }

    private void drawHeader(Gfx g0, double m, double hh, boolean compact) {
        double open = ease(openElapsed / 260.0);
        Gfx g = open >= 1 ? g0 : new Fade(g0, open, -(1 - open) * 8);
        double x = m, y = m, w = width - 2 * m;
        card(g, x, y, w, hh, 18, 12);
        double cy = y + hh / 2;
        g.logo(x + 12, cy - 20, 40);
        double tx = x + 12 + 40 + 12;
        if (!compact) {
            g.text("visudo", tx, cy, 22, WHITE, true);
            tx += g.width("visudo", 22, true) + 20;
        } else {
            tx += 2;
        }

        int active = 0, total = 0;
        for (Model.Cat c : model.categories()) {
            for (Model.Mod mod : c.modules()) {
                total++;
                if (mod.active()) active++;
            }
        }
        String count = active + " / " + total + " yoqilgan";
        String fLabel = "Faqat yoqilganlar";
        double right = x + w - 12;
        double fh = 38, fw = g.width(fLabel, S_OPT, true) + 48;
        double tabsEnd = tx;
        List<String> tabs = model.tabs();
        if (tabsVisible) {
            for (String t : tabs) tabsEnd += g.width(t, S_OPT + 0.5, false) + 22 + 2;
        }
        double countW = g.width(count, S_OPT, false);
        boolean showCount = !compact && (right - fw - 12 - countW - 14) - (tabsEnd + 14) >= 170;
        if (!showCount && (right - fw - 12) - (tabsEnd + 12) < 130) {
            fLabel = "Yoqilgan";
            fw = g.width(fLabel, S_OPT, true) + 48;
        }
        if ((right - fw - 12) - (tabsEnd + 12) < 110) {
            fLabel = "";
            fw = 40;
        }
        double fx = right - fw, fy = cy - fh / 2;

        // tabs
        if (tabsVisible) {
            double bx = tx;
            for (int i = 0; i < tabs.size(); i++) {
                double tw = g.width(tabs.get(i), S_OPT + 0.5, false) + 22;
                boolean hov = over(bx, cy - 17, tw, 34);
                double hv = anim("tab:" + i, hov ? 1 : 0, 0.08);
                if (i == 0) g.round(bx, cy - 17, tw, 34, 11, ACCENT_SOFT_BG);
                if (hv > 0.01) g.round(bx, cy - 17, tw, 34, 11, alpha(HOVER, hv));
                if (selected(-1, "tab:" + i)) focusRing(g, bx, cy - 17, tw, 34, 11);
                g.text(tabs.get(i), bx + 11, cy, S_OPT + 0.5, i == 0 ? WHITE : mix(OFF_TEXT, WHITE, hv), i == 0);
                hits.add(new Hit(bx, cy - 17, tw, 34, Zone.TAB, -1, null, i));
                bx += tw + 2;
            }
        }

        // search
        double searchRight = showCount ? right - fw - 12 - countW - 14 : right - fw - 12;
        double searchLeft = tabsEnd + 12;
        double searchW = clamp(searchRight - searchLeft, 90, 300);
        double sx = searchRight - searchW, sy = cy - 19;
        boolean sFocus = searchFocused;
        g.round(sx, sy, searchW, 38, 12, CTRL);
        g.stroke(sx, sy, searchW, 38, 12, 1, sFocus ? ACCENT_LIGHT : 0x3AFFFFFF);
        if (sFocus || selected(-1, "search")) focusRing(g, sx - 1, sy - 1, searchW + 2, 40, 13);
        g.icon(Icons.SEARCH, sx + 12, cy - 8, 16, sFocus ? ACCENT_LIGHT : MUTED);
        double textX = sx + 36, textMax = searchW - 36 - (st.query.isEmpty() ? 12 : 34);
        if (st.query.isEmpty() && !sFocus) {
            g.text(fit(g, "Modul qidirish", textMax, S_BODY, false), textX, cy, S_BODY, DIM, false);
        } else {
            String q = st.query;
            while (q.length() > 1 && g.width(q, S_BODY, false) > textMax) q = q.substring(1);
            g.text(q, textX, cy, S_BODY, TEXT, false);
            if (sFocus && (lastMs / 530) % 2 == 0) {
                g.rect(textX + g.width(q, S_BODY, false) + 1, cy - 9, 1.6, 18, ACCENT_LIGHT);
            }
            if (!st.query.isEmpty()) {
                boolean hc = over(sx + searchW - 30, sy, 30, 38);
                g.icon(Icons.CLOSE, sx + searchW - 26, cy - 7, 14, hc ? WHITE : MUTED);
            }
        }
        hits.add(new Hit(sx, sy, searchW, 38, Zone.SEARCH, -1, null, 0));
        if (showCount) g.text(count, right - fw - 12 - countW, cy, S_OPT, DIM, false);

        // filter chip
        boolean fOn = st.onlyActive;
        boolean fHover = over(fx, fy, fw, fh);
        double fa = anim("filter", fOn ? 1 : 0, 0.1);
        g.round(fx, fy, fw, fh, 12, CTRL);
        if (fa > 0.01) g.gradient(fx, fy, fw, fh, 12, alpha(ACCENT_HI, fa * 0.95), alpha(ACCENT_LO, fa * 0.95));
        g.stroke(fx, fy, fw, fh, 12, 1, fOn ? 0x66FFFFFF : fHover ? 0x66FFFFFF : 0x3AFFFFFF);
        if (selected(-1, "filter")) focusRing(g, fx - 1, fy - 1, fw + 2, fh + 2, 13);
        if (fLabel.isEmpty()) {
            g.icon(Icons.CHECK, fx + fw / 2 - 8, cy - 8, 16, fOn ? WHITE : MUTED);
        } else {
            g.icon(Icons.CHECK, fx + 14, cy - 8, 16, fOn ? WHITE : MUTED);
            g.text(fLabel, fx + 36, cy, S_OPT, fOn ? WHITE : OFF_TEXT, true);
        }
        hits.add(new Hit(fx, fy, fw, fh, Zone.FILTER, -1, null, 0));
    }

    private static final int ACCENT_SOFT_BG = 0x4A7468FF;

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

    private void drawColumns(Gfx g, double m) {
        List<Model.Cat> cats = model.categories();
        int n = cats.size();
        if (n == 0) return;
        double avail = width - 2 * m;
        double need = n * COL_MIN + (n - 1) * COL_GAP;
        double colW, startX;
        stripMode = need > avail + 0.5;
        if (!stripMode) {
            colW = Math.min(COL_MAX, (avail - (n - 1) * COL_GAP) / n);
            startX = (width - (n * colW + (n - 1) * COL_GAP)) / 2;
            st.strip = 0;
            stripMax = 0;
            anims.put("strip", 0.0);
        } else {
            colW = COL_MIN;
            stripMax = n * colW + (n - 1) * COL_GAP + 2 * m - width;
            st.strip = clamp(st.strip, 0, stripMax);
            startX = m - anim("strip", st.strip, 0.10);
        }
        lastColW = colW;
        lastGap = COL_GAP;
        lastMargin = m;

        for (int c = 0; c < n; c++) {
            double x = startX + c * (colW + COL_GAP);
            Model.Cat cat = cats.get(c);
            Lay lay = lay(cat);
            boolean open = !folded(cat);
            double target = scrollTarget(cat, lay);
            boolean scrolls = open && lay.total > listMax + 0.5;
            double listH = open ? (scrolls ? listMax : lay.total) : 0;
            double panelH = COL_HEAD + (open ? listH + 12 : 0);
            columnRects.add(new double[] {x, colTop, colW, panelH});
            if (x + colW < -30 || x > width + 30) {
                continue;
            }
            double view = anim("sv:" + cat.name(), target, 0.085);
            double ct = ease((openElapsed - c * 45) / 280.0);
            Gfx cg = ct >= 1 ? g : new Fade(g, ct, (1 - ct) * 14);

            card(cg, x, colTop, colW, panelH, 16, 16);
            hits.add(new Hit(x, colTop, colW, panelH, Zone.BLOCK, c, null, 0));

            // header
            int on = 0;
            for (Model.Mod mod : cat.modules()) {
                if (mod.active()) on++;
            }
            double cy = colTop + COL_HEAD / 2;
            double hv = anim("ch:" + c, over(x, colTop, colW, COL_HEAD) ? 1 : 0, 0.08);
            if (hv > 0.01) cg.round(x + 5, colTop + 5, colW - 10, COL_HEAD - 10, 11, alpha(HOVER, hv));
            boolean wide = colW >= 218;
            double tile = 30;
            if (on > 0) cg.gradient(x + 11, cy - tile / 2, tile, tile, 10, ACCENT_HI, ACCENT_LO);
            else cg.round(x + 11, cy - tile / 2, tile, tile, 10, 0xFF2A2940);
            cg.icon(iconFor(cat.name()), x + 11 + 6, cy - 9, 18, on > 0 ? WHITE : ACCENT_LIGHT);
            String cnt = on + "/" + cat.modules().size();
            double cw = cg.width(cnt, S_SMALL, true) + 14;
            double chevX = x + colW - 14 - 14;
            double pillX = wide ? chevX - 8 - cw : x + colW - 11 - cw;
            double nameX = x + 11 + tile + 10;
            cg.text(fit(cg, cat.name(), pillX - 8 - nameX, S_TITLE, true), nameX, cy, S_TITLE, WHITE, true);
            cg.round(pillX, cy - 10, cw, 20, 10, on > 0 ? 0x557468FF : 0x16FFFFFF);
            cg.text(cnt, pillX + 7, cy, S_SMALL, on > 0 ? WHITE : DIM, true);
            if (wide) cg.icon(open ? Icons.DOWN : Icons.RIGHT, chevX, cy - 7, 14, mix(MUTED, WHITE, hv));
            if (selected(c, "head")) focusRing(cg, x + 4, colTop + 4, colW - 8, COL_HEAD - 8, 12);
            hits.add(new Hit(x, colTop, colW, COL_HEAD, Zone.COLUMN_HEAD, c, null, 0));
            if (!open) continue;
            cg.rect(x + 14, colTop + COL_HEAD - 1, colW - 28, 1, LINE);

            double listTop = colTop + COL_HEAD + 5;
            double c0 = listTop, c1 = listTop + listH;
            cg.clip(x, c0, colW, listH);

            // settings backgrounds
            double rowX = x + 6, rowW = colW - 12 - (scrolls ? 5 : 0);
            int i = 0;
            while (i < lay.items.size()) {
                Type t = lay.items.get(i).type;
                if (t == Type.MODULE || t == Type.EMPTY) {
                    i++;
                    continue;
                }
                int j = i;
                while (j + 1 < lay.items.size() && lay.items.get(j + 1).type != Type.MODULE) j++;
                double by0 = listTop + lay.top[i] - view - 1;
                double by1 = listTop + lay.top[j] + lay.items.get(j).height - view + 1;
                if (by1 > c0 && by0 < c1) {
                    cg.round(rowX, by0, rowW, by1 - by0, 11, SET_BG);
                    cg.stroke(rowX, by0, rowW, by1 - by0, 11, 1, 0x14FFFFFF);
                }
                i = j + 1;
            }

            for (i = 0; i < lay.items.size(); i++) {
                Item it = lay.items.get(i);
                double y = listTop + lay.top[i] - view;
                if (y + it.height < c0 - 1 || y > c1 + 1) continue;
                drawItem(cg, c, it, rowX, y, rowW, c0, c1);
            }
            cg.unclip();

            if (scrolls) {
                double trackH = listH - 8;
                double thumbH = Math.max(28, trackH * listH / lay.total);
                double t = maxScroll(lay) == 0 ? 0 : view / maxScroll(lay);
                double sb = anim("sb:" + c, over(x, colTop, colW, panelH) ? 0.75 : 0.3, 0.12);
                cg.round(x + colW - 7, listTop + 4 + (trackH - thumbH) * clamp(t, 0, 1), 3, thumbH, 1.5, alpha(0xFFB9B2FF, sb));
            }
        }
    }

    private void drawItem(Gfx g, int col, Item it, double x, double y, double w, double c0, double c1) {
        double h = it.height, cy = y + h / 2;
        switch (it.type) {
            case MODULE: {
                Model.Mod mod = it.mod;
                boolean on = mod.active();
                boolean open = mod.id().equals(st.expanded);
                double en = anim("en:" + mod.id(), on ? 1 : 0, 0.12);
                double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
                if (en > 0.01) {
                    g.gradient(x, y, w, h, 11, alpha(ON_TOP, en), alpha(ON_BOT, en));
                    g.round(x + 1, y + 11, 3, h - 22, 1.5, alpha(ACCENT_HI, en));
                }
                if (hv > 0.01) g.round(x, y, w, h, 11, alpha(HOVER, hv));
                double dx = x + 18, dr = 4;
                if (en > 0.01) {
                    g.round(dx - dr - 3, cy - dr - 3, 2 * dr + 6, 2 * dr + 6, dr + 3, alpha(0x447468FF, en));
                    g.round(dx - dr, cy - dr, 2 * dr, 2 * dr, dr, alpha(ACCENT_LIGHT, en));
                }
                if (en < 0.99) g.stroke(dx - dr, cy - dr, 2 * dr, 2 * dr, dr, 1.4, alpha(MUTED, 1 - en));
                double nameX = x + 34;
                double nameMax = w - 34 - 40 - (mod.favorite() ? 16 : 0);
                boolean bold = en > 0.5;
                String name = fit(g, mod.title(), nameMax, S_BODY, bold);
                g.text(name, nameX, cy, S_BODY, mix(OFF_TEXT, WHITE, en), bold);
                if (mod.favorite()) g.icon(Icons.STAR, nameX + 6 + g.width(name, S_BODY, bold), cy - 6, 12, ACCENT_LIGHT);
                double gx = x + w - 36;
                double gh = anim("gh:" + it.key, overClip(gx, y, 36, h, c0, c1) ? 1 : 0, 0.08);
                if (open) g.round(gx + 3, cy - 15, 30, 30, 9, 0x557468FF);
                else if (gh > 0.01) g.round(gx + 3, cy - 15, 30, 30, 9, alpha(0x22FFFFFF, gh));
                g.icon(Icons.SLIDERS, gx + 10, cy - 8, 16, open ? WHITE : mix(MUTED, WHITE, gh));
                if (selected(col, it.key)) focusRing(g, x, y, w, h, 11);
                hit(x, y, w - 36, h, Zone.MODULE, col, it, 0, c0, c1);
                hit(gx, y, 36, h, Zone.GEAR, col, it, 0, c0, c1);
                break;
            }
            case GROUP:
                g.text(fit(g, it.label.toUpperCase(Locale.ROOT), w - 28, 11, true), x + 14, cy + 2, 11, ACCENT_LIGHT, true);
                break;
            case OPT:
                drawOption(g, col, it, x, y, w, c0, c1);
                break;
            case BIND: {
                boolean waiting = bindingMod != null && bindingMod.id().equals(it.mod.id());
                double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
                if (hv > 0.01) g.round(x + 2, y, w - 4, h, 9, alpha(HOVER, hv));
                g.text("Tugma", x + 14, cy, S_OPT, TEXT, false);
                String label = waiting ? "Tugmani bosing" : it.mod.bindText();
                double kw = Math.max(44, g.width(label, S_SMALL, true) + 22);
                double kx = x + w - 14 - kw;
                g.round(kx, cy - 12, kw, 25, 8, waiting ? ACCENT_LO : KEY_EDGE);
                g.round(kx, cy - 12, kw, 22, 8, waiting ? ACCENT : mix(KEY_FACE, 0xFF45445E, hv));
                g.stroke(kx, cy - 12, kw, 25, 8, 1, 0x26FFFFFF);
                g.text(label, kx + (kw - g.width(label, S_SMALL, true)) / 2, cy - 1, S_SMALL, WHITE, true);
                if (selected(col, it.key)) focusRing(g, x + 2, y, w - 4, h, 9);
                hit(x, y, w, h, Zone.BIND, col, it, 0, c0, c1);
                break;
            }
            case ALL: {
                double hv = anim("hv:" + it.key, overClip(x + 8, y + 4, w - 16, h - 8, c0, c1) ? 1 : 0, 0.08);
                g.round(x + 8, y + 4, w - 16, h - 8, 10, mix(CTRL, 0xFF24233A, hv));
                g.stroke(x + 8, y + 4, w - 16, h - 8, 10, 1, mix(0xFF3A3950, 0xFF6A6890, hv));
                g.text("Barcha sozlamalar", x + 20, cy, S_OPT, TEXT, false);
                g.icon(Icons.RIGHT, x + w - 36, cy - 7, 14, mix(MUTED, WHITE, hv));
                if (selected(col, it.key)) focusRing(g, x + 8, y + 4, w - 16, h - 8, 10);
                hit(x + 8, y + 4, w - 16, h - 8, Zone.ALL, col, it, 0, c0, c1);
                break;
            }
            case EMPTY:
                g.text(fit(g, it.label, w - 20, S_OPT, false), x + 14, cy, S_OPT, DIM, false);
                break;
        }
    }

    private void drawOption(Gfx g, int col, Item it, double x, double y, double w, double c0, double c1) {
        Model.Opt o = it.opt;
        double h = it.height;
        double left = x + 14, inner = w - 28;
        double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
        if (hv > 0.01) g.round(x + 2, y + 1, w - 4, h - 2, 9, alpha(HOVER, hv));
        hit(x, y, w, h, Zone.OPT, col, it, 0, c0, c1);
        switch (o.kind()) {
            case BOOL: {
                double cy = y + h / 2;
                g.text(fit(g, o.title(), inner - 52, S_OPT, false), left, cy, S_OPT, TEXT, false);
                double sw = anim("sw:" + it.key, o.bool() ? 1 : 0, 0.09);
                double tw = 38, th = 22, sx = left + inner - tw, sy = cy - th / 2;
                g.round(sx, sy, tw, th, 11, TRACK);
                if (sw > 0.01) g.gradient(sx, sy, tw, th, 11, alpha(ACCENT_HI, sw), alpha(ACCENT_LO, sw));
                if (sw < 0.99) g.stroke(sx, sy, tw, th, 11, 1, alpha(CTRL_LINE, 1 - sw));
                double kx = sx + 3 + sw * (tw - 6 - 16);
                g.round(kx - 0.5, sy + 3.8, 17, 17, 8.5, 0x44000000);
                g.round(kx, sy + 3, 16, 16, 8, mix(0xFFC9C9DA, WHITE, sw));
                break;
            }
            case NUMBER: {
                double v = dragOpt == o ? dragValue : o.number();
                String value = format(v, o.decimals());
                double vw = g.width(value, S_OPT, true);
                g.text(fit(g, o.title(), inner - vw - 10, S_OPT, false), left, y + 16, S_OPT, TEXT, false);
                g.text(value, left + inner - vw, y + 16, S_OPT, WHITE, true);
                if (o.slider() && o.max() > o.min()) {
                    double t = clamp((v - o.min()) / (o.max() - o.min()), 0, 1);
                    double ty = y + 41;
                    double kc = left + 8 + (inner - 16) * t;
                    g.round(left, ty - 2.5, inner, 5, 2.5, TRACK);
                    g.gradient(left, ty - 2.5, Math.max(5, kc - left), 5, 2.5, ACCENT_HI, ACCENT_LO);
                    boolean drag = dragOpt == o;
                    double kr = drag ? 9 : 8;
                    g.round(kc - kr - 0.5, ty - kr + 1.2, 2 * kr + 1, 2 * kr + 1, kr + 0.5, 0x4D000000);
                    g.round(kc - kr, ty - kr, 2 * kr, 2 * kr, kr, WHITE);
                    g.round(kc - 3, ty - 3, 6, 6, 3, drag ? ACCENT_LO : ACCENT);
                    hit(left - 3, y + 26, inner + 6, h - 26, Zone.SLIDER, col, it, 0, c0, c1);
                } else {
                    double bw = (inner - 8) / 2, by = y + 31, bh = 26;
                    for (int k = 0; k < 2; k++) {
                        double bx = left + k * (bw + 8);
                        boolean hb = overClip(bx, by, bw, bh, c0, c1);
                        double bh2 = anim("nb:" + it.key + k, hb ? 1 : 0, 0.08);
                        g.round(bx, by, bw, bh, 9, mix(CTRL, 0xFF26253C, bh2));
                        g.stroke(bx, by, bw, bh, 9, 1, mix(0xFF3A3950, 0xFF6A6890, bh2));
                        g.icon(k == 0 ? Icons.MINUS : Icons.PLUS, bx + bw / 2 - 7, by + bh / 2 - 7, 14, mix(OFF_TEXT, WHITE, bh2));
                        hit(bx, by, bw, bh, k == 0 ? Zone.MINUS : Zone.PLUS, col, it, 0, c0, c1);
                    }
                }
                break;
            }
            case CHOICE: {
                g.text(fit(g, o.title(), inner, S_OPT, false), left, y + 16, S_OPT, TEXT, false);
                double fy = y + 31, fh = 28;
                g.round(left, fy, inner, fh, 9, CTRL);
                g.stroke(left, fy, inner, fh, 9, 1, 0xFF3A3950);
                boolean hl = overClip(left, fy, 40, fh, c0, c1), hr = overClip(left + inner - 40, fy, 40, fh, c0, c1);
                g.icon(Icons.LEFT, left + 8, fy + fh / 2 - 7, 14, hl ? WHITE : MUTED);
                g.icon(Icons.RIGHT, left + inner - 22, fy + fh / 2 - 7, 14, hr ? WHITE : MUTED);
                String s = fit(g, o.value(), inner - 56, S_OPT, true);
                g.text(s, left + (inner - g.width(s, S_OPT, true)) / 2, fy + fh / 2, S_OPT, WHITE, true);
                break;
            }
            default: {
                double cy = y + h / 2;
                g.text(fit(g, o.title(), inner - 24, S_OPT, false), left, cy, S_OPT, TEXT, false);
                g.icon(Icons.RIGHT, left + inner - 14, cy - 7, 14, mix(MUTED, WHITE, hv));
                break;
            }
        }
        if (selected(col, it.key)) focusRing(g, x + 2, y + 1, w - 4, h - 2, 9);
    }

    static String format(double v, int decimals) {
        String s = new BigDecimal(v).setScale(Math.max(0, decimals), RoundingMode.HALF_UP).toPlainString();
        if (s.indexOf('.') >= 0) {
            s = s.replaceAll("0+$", "");
            if (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        }
        return s.equals("-0") ? "0" : s;
    }

    /** Fades at the screen edges and arrow buttons when the columns do not all fit. */
    private void drawStrip(Gfx g, double m, double colBottom) {
        if (!stripMode) return;
        double view = anims.getOrDefault("strip", 0.0);
        double top = colTop - 6, hgt = colBottom - top + 6;
        int bands = 16;
        double fw = 44;
        for (int k = 0; k < bands; k++) {
            double f = 1 - (double) k / bands;
            int a = (int) Math.round(0xB4 * f * f);
            if (view > 2) g.rect(k * fw / bands, top, fw / bands, hgt, (a << 24) | 0x080716);
            if (view < stripMax - 2) g.rect(width - (k + 1) * fw / bands, top, fw / bands, hgt, (a << 24) | 0x080716);
        }
        double by = (colTop + colBottom) / 2 - 18;
        for (int dir = -1; dir <= 1; dir += 2) {
            if (dir < 0 ? view <= 2 : view >= stripMax - 2) continue;
            double bx = dir < 0 ? 6 : width - 6 - 36;
            boolean hb = over(bx, by, 36, 36);
            double ha = anim("arrow" + dir, hb ? 1 : 0, 0.08);
            g.shadow(bx, by, 36, 36, 18, 8, 0x70000000);
            g.gradient(bx, by, 36, 36, 18, mix(PANEL_TOP, 0xF4363558, ha), mix(PANEL_BOT, 0xF42A2944, ha));
            g.stroke(bx, by, 36, 36, 18, 1, 0x40FFFFFF);
            g.icon(dir < 0 ? Icons.LEFT : Icons.RIGHT, bx + 9, by + 9, 18, mix(OFF_TEXT, WHITE, ha));
            hits.add(new Hit(bx, by, 36, 36, Zone.STRIP, -1, null, dir));
        }
    }

    private List<String[]> hints() {
        List<String[]> h = new ArrayList<>();
        if (bindingMod != null) {
            h.add(new String[] {"Tugma", "yangi bind"});
            h.add(new String[] {"Esc", "Bindni o'chirish"});
            return h;
        }
        if (searchFocused) {
            h.add(new String[] {"Yozing", "Qidiruv"});
            h.add(new String[] {"Strelkalar", "Harakat"});
            h.add(new String[] {"Enter", "Yoqish"});
            h.add(new String[] {"Esc", "Tozalash"});
            return h;
        }
        if (selected(selCol, selKey) && selKey.indexOf('#') >= 0) {
            h.add(new String[] {"Chap / O'ng", "Qiymat"});
            h.add(new String[] {"Enter", "Tanlash"});
            h.add(new String[] {"Delete", "Tiklash"});
            h.add(new String[] {"Tab", "Yopish"});
            return h;
        }
        h.add(new String[] {"Chap tugma", "Yoqish"});
        h.add(new String[] {"O'ng tugma", "Sozlamalar"});
        h.add(new String[] {"Strelkalar", "Harakat"});
        h.add(new String[] {"Enter", "Yoqish"});
        h.add(new String[] {"Tab", "Sozlamalar"});
        h.add(new String[] {"/", "Qidirish"});
        h.add(new String[] {"Esc", "Yopish"});
        return h;
    }

    private void drawKeyBar(Gfx g0, double m) {
        double open = ease((openElapsed - 120) / 260.0);
        Gfx g = open >= 1 ? g0 : new Fade(g0, open, (1 - open) * 8);
        List<String[]> hints = hints();
        double total;
        while (true) {
            total = 16;
            for (String[] k : hints) total += g.width(k[0], S_SMALL, true) + 16 + 8 + g.width(k[1], S_SMALL, false) + 20;
            if (total <= width - 2 * m || hints.size() <= 2) break;
            hints.remove(hints.size() - 2);
        }
        total -= 6;
        double bh = 36, x = (width - total) / 2, y = height - m - bh;
        card(g, x, y, total, bh, 14, 10);
        double cx = x + 14, cy = y + bh / 2;
        for (String[] k : hints) {
            double kw = g.width(k[0], S_SMALL, true) + 16;
            g.round(cx, cy - 11, kw, 23, 7, KEY_EDGE);
            g.round(cx, cy - 11, kw, 20, 7, KEY_FACE);
            g.text(k[0], cx + 8, cy - 1.5, S_SMALL, TEXT, true);
            cx += kw + 8;
            g.text(k[1], cx, cy, S_SMALL, OFF_TEXT, false);
            cx += g.width(k[1], S_SMALL, false) + 20;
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
        if (desc == null || desc.isEmpty() || now - hoverSince < 450) return;

        double size = S_OPT, lineH = 19, maxW = clamp(width * 0.3, 210, 300);
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : desc.split("\\s+")) {
            if (line.length() > 0 && g.width(line + " " + word, size, false) > maxW) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lines.add(line.toString());
        if (lines.size() > 6) lines = new ArrayList<>(lines.subList(0, 6));
        double w = 0;
        for (String s : lines) w = Math.max(w, g.width(s, size, false));
        w += 26;
        double h = lines.size() * lineH + 20;
        double x = Math.min(mouseX + 16, width - w - 8);
        double y = mouseY + 20;
        if (y + h > height - 8) y = mouseY - h - 12;
        double fade = ease((now - hoverSince - 450) / 140.0);
        Gfx t = fade >= 1 ? g : new Fade(g, fade, (1 - fade) * 4);
        t.layer(1);
        t.shadow(x, y, w, h, 12, 12, 0x80000000);
        t.gradient(x, y, w, h, 12, 0xFA2B2A44, 0xFA1D1C30);
        t.stroke(x, y, w, h, 12, 1, 0x40FFFFFF);
        for (int i = 0; i < lines.size(); i++) t.text(lines.get(i), x + 13, y + 10 + lineH / 2 + i * lineH, size, TEXT, false);
        t.layer(0);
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
        double t = clamp((x - dragX) / dragW, 0, 1);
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
        // If the settings would open mostly below the visible part, bring the module towards the top.
        Model.Cat cat = model.categories().get(col);
        Lay l = lay(cat);
        int first = -1, last = -1;
        for (int i = 0; i < l.items.size(); i++) {
            if (l.items.get(i).mod == m) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0) return;
        double s = scrollTarget(cat, l);
        double bottom = l.top[last] + l.items.get(last).height;
        if (bottom > s + listMax) st.scroll.put(cat.name(), clamp(Math.min(l.top[first], bottom - listMax), 0, maxScroll(l)));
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
            if (button == 1 || (button == 0 && !st.query.isEmpty() && x > hit.x + hit.w - 30)) st.query = "";
            return;
        }
        Item it = hit.item;
        if (button == 2) {
            if (it != null && it.mod != null) pendingBind = it.mod;
            return;
        }
        if (button != 0 && button != 1) return;

        switch (hit.zone) {
            case STRIP:
                st.strip = clamp(st.strip + hit.index * (lastColW + lastGap), 0, stripMax);
                break;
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
                    dragX = hit.x + 3 + 8;
                    dragW = Math.max(1, hit.w - 6 - 16);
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
                    boolean back = button == 1 || x < hit.x + 40;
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
        scroll(x, y, 0, amount, false);
    }

    /** Mouse wheel. dx is the horizontal wheel; with shift the vertical wheel moves the columns sideways. */
    public void scroll(double x, double y, double dx, double dy, boolean shift) {
        mouseX = x;
        mouseY = y;
        if (dragOpt != null) return;
        double horizontal = dx != 0 ? dx : (shift ? dy : 0);
        if (horizontal != 0) {
            if (stripMode) st.strip = clamp(st.strip - horizontal * 90, 0, stripMax);
            return;
        }
        if (dy == 0) return;
        List<Model.Cat> cats = model.categories();
        for (int c = 0; c < columnRects.size() && c < cats.size(); c++) {
            double[] r = columnRects.get(c);
            if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) {
                Model.Cat cat = cats.get(c);
                Lay l = lay(cat);
                double s = st.scroll.getOrDefault(cat.name(), 0.0) - dy * 64;
                st.scroll.put(cat.name(), clamp(s, 0, maxScroll(l)));
                return;
            }
        }
        if (stripMode) st.strip = clamp(st.strip - dy * 90, 0, stripMax);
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
            if (tabsVisible) {
                for (int i = 0; i < model.tabs().size(); i++) keys.add("tab:" + i);
            }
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
        Lay l = lay(cat);
        double s = scrollTarget(cat, l);
        if (selKey.equals("head")) {
            s = 0;
        } else {
            int index = -1;
            for (int i = 0; i < l.items.size(); i++) {
                if (l.items.get(i).key.equals(selKey)) index = i;
            }
            if (index >= 0) {
                double top = l.top[index], bottom = top + l.items.get(index).height;
                if (index > 0 && l.items.get(index - 1).type == Type.GROUP) top = l.top[index - 1];
                if (top < s) s = top;
                else if (bottom > s + listMax) s = bottom - listMax;
            }
        }
        st.scroll.put(cat.name(), clamp(s, 0, maxScroll(l)));
        if (stripMode) {
            double cx = lastMargin + selCol * (lastColW + lastGap);
            double lo = cx - lastMargin, hi = cx + lastColW + lastMargin;
            if (lo < st.strip) st.strip = lo;
            else if (hi > st.strip + width) st.strip = hi - width;
            st.strip = clamp(st.strip, 0, stripMax);
        }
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
        st.strip = 0;
    }
}
