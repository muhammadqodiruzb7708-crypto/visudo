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
 * The drawn half of the column menu ({@link MenuCore} adds mouse and keyboard). Everything is measured in design units; the caller picks how many device
 * pixels one unit is ({@link #unitFor}) and passes the viewport size in units, so the same code serves every screen.
 */
public abstract class MenuView {
    // ---- icons (see Icons) ---------------------------------------------------------------
    public static final int I_COMBAT = Icons.COMBAT, I_PLAYER = Icons.PLAYER, I_MOVEMENT = Icons.MOVEMENT,
        I_RENDER = Icons.RENDER, I_WORLD = Icons.WORLD, I_MISC = Icons.MISC, I_SLIDERS = Icons.SLIDERS,
        I_STAR = Icons.STAR, I_AUTOPILOT = Icons.AUTOPILOT;

    // ---- keys (GLFW) ---------------------------------------------------------------------
    public static final int K_ESC = 256, K_ENTER = 257, K_TAB = 258, K_BACKSPACE = 259, K_DELETE = 261,
        K_RIGHT = 262, K_LEFT = 263, K_DOWN = 264, K_UP = 265, K_KP_ENTER = 335, K_F = 70;

    // ---- text sizes ----------------------------------------------------------------------
    static final double S_TITLE = 15, S_BODY = 14, S_OPT = 13, S_SMALL = 12;

    static final double COL_HEAD = 50, ROW_H = 38, GAP = 2, COL_GAP = 10, COL_MIN = 190, COL_MAX = 252;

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
        /** Ochiq sahifa: null - modullar, qolgani {@link Model#page}. */
        String page;

        /** Opens the settings of one module (used by tests). */
        public void expand(String moduleId) {
            expanded = moduleId;
            page = null;
        }

        /** Menyu keyingi safar shu sahifada ochiladi (null - modullar). */
        public void open(String page) {
            this.page = page;
        }
    }

    enum Type {MODULE, GROUP, OPT, BIND, ALL, EMPTY, THEME, TEXT, SWITCH, STAR, RESET, BACK, SAMPLE}

    static final class Item {
        final Type type;
        final Model.Mod mod;
        final Model.Opt opt;
        final String key;
        final String label;
        final double height;
        Theme.Palette palette;
        List<String> lines;

        Item(Type type, Model.Mod mod, Model.Opt opt, String key, String label, double height) {
            this.type = type;
            this.mod = mod;
            this.opt = opt;
            this.key = key;
            this.label = label;
            this.height = height;
        }

        boolean selectable() {
            return type != Type.GROUP && type != Type.EMPTY && type != Type.TEXT && type != Type.SAMPLE;
        }
    }

    /** The rows of one column with their offsets from the top of the list. */
    static final class Lay {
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

    enum Zone {BLOCK, SEARCH, FILTER, TAB, COLUMN_HEAD, MODULE, GEAR, OPT, SLIDER, MINUS, PLUS, BIND, ALL, STRIP, STAR, SEGMENT, VALUE, CHANNEL, SWATCH, RESET}

    static final class Hit {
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

    final Model model;
    final State st;
    final List<Hit> hits = new ArrayList<>();
    final List<double[]> columnRects = new ArrayList<>();
    final Map<String, Double> anims = new HashMap<>();

    double width = 1240, height = 640, mouseX = -1, mouseY = -1;
    double colTop = 90, listMax = 400, lastColW = COL_MIN, lastGap = COL_GAP, lastMargin = 16, stripMax;
    boolean stripMode;
    long lastMs = -1, openMs = -1;
    double dt;
    boolean searchFocused;
    boolean keyboard;
    int selCol = 0;
    String selKey = "head";

    Model.Opt dragOpt;
    double dragX, dragW, dragValue;
    int dragChannel = -1;
    String openColor;
    double[] hsv = {0, 0, 0};
    Model.Opt editOpt;
    String editText = "";
    String resetArmed;
    long resetAt;

    Theme th = Theme.now();
    Theme.Look look = Theme.look();
    double dens = 1, pageMs = -1, pageElapsed;
    int panelTop, panelBottom;
    List<Model.Cat> frameCats;
    Gfx raw, last, sampleGfx;
    Model.Mod pendingBind;
    Model.Mod bindingMod;

    String hoverKey = "";
    long hoverSince;

    MenuView(Model model, State state) {
        this.model = model;
        this.st = state;
    }

    public boolean searchFocused() {
        return searchFocused;
    }

    /** Shu kadrdagi ustunlar (sahifaga qarab). */
    List<Model.Cat> cats() {
        if (frameCats == null) {
            if (st.page != null) {
                frameCats = model.page(st.page);
                if (frameCats.isEmpty()) st.page = null;
            }
            if (st.page == null) frameCats = model.categories();
        }
        return frameCats;
    }

    /** Boshqa sahifaga o'tadi; ustunlar yana ohista ochiladi. */
    public void go(String page) {
        if (java.util.Objects.equals(st.page, page)) return;
        st.page = page;
        frameCats = null;
        st.strip = 0;
        anims.put("strip", 0.0);
        st.query = "";
        openColor = null;
        editOpt = null;
        resetArmed = null;
        pageMs = lastMs;
        selCol = 0;
        selKey = "head";
    }

    String key(Model.Cat c) {
        return st.page == null ? c.name() : st.page + "/" + c.name();
    }

    int[] backdrop() {
        if (look.backdrop() == Theme.Backdrop.CLEAR) return new int[] {0, 0};
        if (look.backdrop() == Theme.Backdrop.DIM) return new int[] {alpha(0xFF000000, look.backdropAlpha() * 0.85), alpha(0xFF000000, look.backdropAlpha())};
        int[] out = th.backdrop.clone();
        for (int i = 0; i < out.length; i++) out[i] = alpha(out[i], look.backdropAlpha());
        return out;
    }

    // =====================================================================================
    // small helpers
    // =====================================================================================

    double anim(String key, double target, double tau) {
        Double cur = anims.get(key);
        if (cur == null || look.speed() <= 0) {
            anims.put(key, target);
            return target;
        }
        double v = cur + (target - cur) * (1 - Math.exp(-dt * look.speed() / tau));
        if (Math.abs(v - target) < 0.002) v = target;
        anims.put(key, v);
        return v;
    }

    static int mix(int a, int b, double t) {
        return Theme.mix(a, b, t);
    }

    static int alpha(int argb, double f) {
        return Theme.alpha(argb, f);
    }

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static String fit(Gfx g, String s, double max, double size, boolean bold) {
        if (g.width(s, size, bold) <= max) return s;
        int n = s.length();
        while (n > 1 && g.width(s.substring(0, n) + "..", size, bold) > max) n--;
        return s.substring(0, n).trim() + "..";
    }

    // =====================================================================================
    // model helpers
    // =====================================================================================

    boolean matches(Model.Mod m, String q) {
        if (q.isEmpty()) return true;
        if (m.title().toLowerCase(Locale.ROOT).contains(q) || m.id().toLowerCase(Locale.ROOT).contains(q)) return true;
        for (String a : m.aliases()) {
            if (a.toLowerCase(Locale.ROOT).contains(q)) return true;
        }
        if (q.length() >= 3) {
            for (Model.Opt o : m.options()) {
                if (o.matches(q)) return true;
            }
        }
        return false;
    }

    boolean folded(Model.Cat c) {
        return st.query.isEmpty() && st.folded.contains(key(c));
    }

    List<Item> items(Model.Cat cat) {
        String q = st.query.trim().toLowerCase(Locale.ROOT);
        if (cat.options() != null) return rows(cat, q);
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
            out.add(new Item(Type.MODULE, m, null, m.id(), m.title(), ROW_H * dens));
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
                if (groups.size() > 1 && !o.group().isEmpty() && !o.group().equals(group)) {
                    group = o.group();
                    out.add(new Item(Type.GROUP, m, null, m.id() + "@" + index, group, 26 * dens));
                }
                String k = m.id() + "#" + index;
                out.add(new Item(Type.OPT, m, o, k, o.title(), height(o, k)));
            }
            out.add(new Item(Type.BIND, m, null, m.id() + "$bind", "", 40 * dens));
            out.add(new Item(Type.ALL, m, null, m.id() + "$all", "", 42 * dens));
        }
        if (out.isEmpty()) out.add(new Item(Type.EMPTY, null, null, "empty", "Hech narsa topilmadi", ROW_H));
        return out;
    }

    double height(Model.Opt o, String key) {
        switch (o.kind()) {
            case NUMBER:
                return (o.slider() ? 56 : 62) * dens;
            case CHOICE:
                return 64 * dens;
            case ACTION:
                return 42 * dens;
            case COLOR:
                return key.equals(openColor) ? 40 * dens + 3 * 26 + 6 : 40 * dens;
            default:
                return 38 * dens;
        }
    }

    /** Sozlamalar ustunining qatorlari: galereya, modul haqida yoki oddiy sozlamalar. */
    List<Item> rows(Model.Cat cat, String q) {
        List<Item> out = new ArrayList<>();
        String base = cat.name();
        Model.Mod m = cat.owner();
        if (cat.about() && q.isEmpty()) {
            List<String> lines = wrap(last, m.description(), lastColW - 46, S_OPT, 12);
            Item text = new Item(Type.TEXT, m, null, base + "$text", m.description(), lines.size() * 18 + 14);
            text.lines = lines;
            out.add(text);
            out.add(new Item(Type.SWITCH, m, null, base + "$on", "Yoqilgan", 38 * dens));
            out.add(new Item(Type.STAR, m, null, base + "$star", "Sevimli", 38 * dens));
            out.add(new Item(Type.BIND, m, null, base + "$bind", "", 40 * dens));
            out.add(new Item(Type.BACK, m, null, base + "$back", "Modullarga qaytish", 42 * dens));
        }
        if (cat.gallery()) {
            for (Theme.Palette p : model.themes()) {
                if (!q.isEmpty() && !p.title().toLowerCase(Locale.ROOT).contains(q)) continue;
                Item it = new Item(Type.THEME, null, null, base + "$" + p.id(), p.title(), 54 * dens);
                it.palette = p;
                out.add(it);
            }
        }
        if (cat.sample() && q.isEmpty()) out.add(new Item(Type.SAMPLE, null, null, base + "$sample", "", 100));
        int i = 0;
        for (Model.Opt o : cat.options()) {
            String k = base + "#" + i++;
            if (!o.visible() || !q.isEmpty() && !o.matches(q)) continue;
            out.add(new Item(Type.OPT, m, o, k, o.title(), height(o, k)));
        }
        if (out.isEmpty()) out.add(new Item(Type.EMPTY, null, null, "empty", q.isEmpty() ? "Sozlama yo'q" : "Hech narsa topilmadi", ROW_H));
        return out;
    }

    static List<String> wrap(Gfx g, String text, double max, double size, int most) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String next = line.length() == 0 ? word : line + " " + word;
            double w = g == null ? next.length() * size * 0.55 : g.width(next, size, false);
            if (line.length() > 0 && w > max) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lines.add(line.toString());
        return lines.size() > most ? new ArrayList<>(lines.subList(0, most)) : lines;
    }

    Lay lay(Model.Cat cat) {
        return new Lay(items(cat));
    }

    double maxScroll(Lay l) {
        return Math.max(0, l.total - listMax);
    }

    double scrollTarget(Model.Cat cat, Lay l) {
        double s = clamp(st.scroll.getOrDefault(key(cat), 0.0), 0, maxScroll(l));
        st.scroll.put(key(cat), s);
        return s;
    }

    // =====================================================================================
    // drawing
    // =====================================================================================

    double openElapsed;
    boolean tabsVisible = true, iconTabs;

    public void draw(Gfx g0, double w, double h, long timeMs) {
        th = Theme.at(timeMs);
        look = Theme.look();
        dens = look.density();
        panelTop = alpha(th.panelTop, look.opacity());
        panelBottom = alpha(th.panelBottom, look.opacity());
        raw = g0;
        Gfx g = new Styled(g0, look.round(), look.shadow());
        last = g;
        frameCats = null;
        this.width = w;
        this.height = h;
        if (lastMs < 0) {
            lastMs = timeMs;
            openMs = timeMs;
            pageMs = timeMs;
        }
        dt = clamp((timeMs - lastMs) / 1000.0, 0, 0.1);
        lastMs = timeMs;
        double speed = look.speed() <= 0 ? 1e6 : look.speed();
        openElapsed = (timeMs - openMs) * speed;
        pageElapsed = (timeMs - pageMs) * speed;
        hits.clear();
        columnRects.clear();
        cats();
        if (bindingMod != null && !model.binding()) bindingMod = null;

        boolean compact = w < 780 || h < 470;
        double m = w < 780 ? 10 : 16;
        double headerH = compact ? 54 : 62;
        boolean keyBar = h >= 480;
        tabsVisible = true;
        iconTabs = w < 900;
        colTop = m + headerH + 12;
        double colBottom = h - m - (keyBar ? 44 : 0);
        listMax = Math.max(ROW_H * 2, colBottom - colTop - COL_HEAD - 12);

        g.layer(0);
        g.scrim(w, h, backdrop());
        drawColumns(g, m);
        drawHeader(g, m, headerH, compact);
        drawStrip(g, m, colBottom);
        if (keyBar) drawKeyBar(g, m);
        drawTooltip(g, timeMs);
    }

    double ease(double t) {
        t = clamp(t, 0, 1);
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    boolean over(double x, double y, double w, double h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    boolean overClip(double x, double y, double w, double h, double c0, double c1) {
        return mouseX >= x && mouseX < x + w && mouseY >= Math.max(y, c0) && mouseY < Math.min(y + h, c1);
    }

    void hit(double x, double y, double w, double h, Zone zone, int col, Item item, int index, double c0, double c1) {
        double y0 = Math.max(y, c0), y1 = Math.min(y + h, c1);
        if (y1 > y0) hits.add(new Hit(x, y0, w, y1 - y0, zone, col, item, index));
    }

    boolean selected(int col, String key) {
        return keyboard && selCol == col && selKey.equals(key);
    }

    void focusRing(Gfx g, double x, double y, double w, double h, double r) {
        g.stroke(x, y, w, h, r, 2, th.accentText);
    }

    void card(Gfx g, double x, double y, double w, double h, double r, double shadow) {
        if (shadow > 0) g.shadow(x, y, w, h, r, shadow, alpha(0x58000000, look.opacity()));
        g.gradient(x, y, w, h, r, panelTop, panelBottom);
        g.stroke(x, y, w, h, r, 1, th.rim);
    }

    void drawHeader(Gfx g0, double m, double hh, boolean compact) {
        double open = ease(openElapsed / 260.0);
        Gfx g = open >= 1 ? g0 : new Fade(g0, open, -(1 - open) * 8);
        double x = m, y = m, w = width - 2 * m;
        card(g, x, y, w, hh, 18, 12);
        double cy = y + hh / 2;
        g.logo(x + 12, cy - 20, 40);
        double tx = x + 12 + 40 + 12;
        if (!compact) {
            g.text("visudo", tx, cy, 22, th.strong, true);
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
        boolean modulesPage = st.page == null, canReset = !modulesPage && !st.page.equals("profiles");
        boolean armed = canReset && st.page.equals(resetArmed) && lastMs - resetAt < 4000;
        String fLabel = modulesPage ? "Faqat yoqilganlar" : armed ? "Rostdanmi?" : "Asl holatga";
        double right = x + w - 12;
        double fh = 38, fw = modulesPage || canReset ? g.width(fLabel, S_OPT, true) + 48 : -12;
        double tabsEnd = tx;
        List<String> tabs = model.tabs();
        if (tabsVisible) {
            for (String t : tabs) tabsEnd += tabWidth(g, t) + 2;
        }
        double countW = g.width(count, S_OPT, false);
        boolean showCount = modulesPage && !compact && (right - fw - 12 - countW - 14) - (tabsEnd + 14) >= 170;
        if (modulesPage && !showCount && (right - fw - 12) - (tabsEnd + 12) < 130) {
            fLabel = "Yoqilgan";
            fw = g.width(fLabel, S_OPT, true) + 48;
        }
        if (fw > 0 && !armed && (right - fw - 12) - (tabsEnd + 12) < 110) {
            fLabel = "";
            fw = 40;
        }
        double fx = right - fw, fy = cy - fh / 2;

        // tabs
        if (tabsVisible) {
            double bx = tx;
            for (int i = 0; i < tabs.size(); i++) {
                double tw = tabWidth(g, tabs.get(i));
                String to = model.tabPage(i);
                boolean here = to == null ? st.page == null || st.page.startsWith("mod:") : to.equals(st.page);
                boolean hov = over(bx, cy - 17, tw, 34);
                double hv = anim("tab:" + i, hov ? 1 : 0, 0.08), on = anim("tabon:" + i, here ? 1 : 0, 0.1);
                if (on > 0.01) g.gradient(bx, cy - 17, tw, 34, 11, alpha(th.rowTop, on), alpha(th.rowBottom, on));
                if (hv > 0.01) g.round(bx, cy - 17, tw, 34, 11, alpha(th.hover, hv));
                if (selected(-1, "tab:" + i)) focusRing(g, bx, cy - 17, tw, 34, 11);
                int ink = mix(th.off, th.strong, Math.max(hv, on));
                int icon = i == 0 ? Icons.MISC : i == 1 ? Icons.PALETTE : Icons.SAVE;
                g.icon(icon, bx + 10, cy - 8, 16, on > 0.5 ? th.accentText : ink);
                if (!iconTabs) g.text(tabs.get(i), bx + 32, cy, S_OPT + 0.5, ink, on > 0.5);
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
        g.round(sx, sy, searchW, 38, 12, th.control);
        g.stroke(sx, sy, searchW, 38, 12, 1, sFocus ? th.accentText : th.controlLine);
        if (sFocus || selected(-1, "search")) focusRing(g, sx - 1, sy - 1, searchW + 2, 40, 13);
        g.icon(Icons.SEARCH, sx + 12, cy - 8, 16, sFocus ? th.accentText : th.muted);
        double textX = sx + 36, textMax = searchW - 36 - (st.query.isEmpty() ? 12 : 34);
        if (st.query.isEmpty() && !sFocus) {
            g.text(fit(g, modulesPage ? "Modul qidirish" : "Sozlama qidirish", textMax, S_BODY, false), textX, cy, S_BODY, th.dim, false);
        } else {
            String q = st.query;
            while (q.length() > 1 && g.width(q, S_BODY, false) > textMax) q = q.substring(1);
            g.text(q, textX, cy, S_BODY, th.text, false);
            if (sFocus && (lastMs / 530) % 2 == 0) {
                g.rect(textX + g.width(q, S_BODY, false) + 1, cy - 9, 1.6, 18, th.accentText);
            }
            if (!st.query.isEmpty()) {
                boolean hc = over(sx + searchW - 30, sy, 30, 38);
                g.icon(Icons.CLOSE, sx + searchW - 26, cy - 7, 14, hc ? th.strong : th.muted);
            }
        }
        hits.add(new Hit(sx, sy, searchW, 38, Zone.SEARCH, -1, null, 0));
        if (showCount) g.text(count, right - fw - 12 - countW, cy, S_OPT, th.dim, false);

        if (fw <= 0) return;
        if (!modulesPage) {
            double hv = anim("reset", over(fx, fy, fw, fh) ? 1 : 0, 0.08);
            g.round(fx, fy, fw, fh, 12, mix(th.control, armed ? Theme.BAD : th.controlHover, armed ? 0.35 : hv));
            g.stroke(fx, fy, fw, fh, 12, 1, armed ? Theme.BAD : mix(th.controlLine, th.strong, 0.25 * hv));
            if (selected(-1, "filter")) focusRing(g, fx - 1, fy - 1, fw + 2, fh + 2, 13);
            g.icon(Icons.UNDO, fLabel.isEmpty() ? fx + fw / 2 - 8 : fx + 13, cy - 8, 16, mix(th.muted, th.strong, hv));
            if (!fLabel.isEmpty()) g.text(fLabel, fx + 36, cy, S_OPT, armed ? th.strong : mix(th.off, th.strong, hv), true);
            hits.add(new Hit(fx, fy, fw, fh, Zone.RESET, -1, null, 0));
            return;
        }
        // filter chip
        boolean fOn = st.onlyActive;
        boolean fHover = over(fx, fy, fw, fh);
        double fa = anim("filter", fOn ? 1 : 0, 0.1);
        g.round(fx, fy, fw, fh, 12, th.control);
        if (fa > 0.01) g.gradient(fx, fy, fw, fh, 12, alpha(th.accentHi, fa * 0.95), alpha(th.accentLo, fa * 0.95));
        g.stroke(fx, fy, fw, fh, 12, 1, fOn || fHover ? mix(th.controlLine, th.strong, 0.25) : th.controlLine);
        if (selected(-1, "filter")) focusRing(g, fx - 1, fy - 1, fw + 2, fh + 2, 13);
        int ink = fOn ? th.ink(th.accent) : th.off;
        g.icon(Icons.CHECK, fLabel.isEmpty() ? fx + fw / 2 - 8 : fx + 14, cy - 8, 16, fOn ? ink : th.muted);
        if (!fLabel.isEmpty()) g.text(fLabel, fx + 36, cy, S_OPT, ink, true);
        hits.add(new Hit(fx, fy, fw, fh, Zone.FILTER, -1, null, 0));
    }

    double tabWidth(Gfx g, String t) {
        return iconTabs ? 36 : g.width(t, S_OPT + 0.5, true) + 44;
    }

    static int iconFor(String category) {
        switch (category) {
            case "Mavzular":
            case Design.COLORS:
                return Icons.PALETTE;
            case Design.SHAPE:
                return I_SLIDERS;
            case Design.GAME:
                return I_RENDER;
            case Design.MARKS:
                return Icons.PLACE;
            case Design.AUTO:
                return I_WORLD;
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
            case "Botlar":
                return I_AUTOPILOT;
            default:
                return I_MISC;
        }
    }

    void drawColumns(Gfx g, double m) {
        List<Model.Cat> cats = cats();
        int n = cats.size();
        if (n == 0) return;
        double avail = width - 2 * m;
        double need = n * COL_MIN + (n - 1) * COL_GAP;
        double colW, startX, colMax = st.page == null ? COL_MAX : 300;
        stripMode = need > avail + 0.5;
        if (!stripMode) {
            colW = Math.min(colMax, (avail - (n - 1) * COL_GAP) / n);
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
            double view = anim("sv:" + key(cat), target, 0.085);
            double ct = ease((pageElapsed - c * 45) / 280.0);
            Gfx cg = ct >= 1 ? g : new Fade(g, ct, (1 - ct) * 14);
            sampleGfx = ct >= 1 ? raw : new Fade(raw, ct, (1 - ct) * 14);

            card(cg, x, colTop, colW, panelH, 16, 16);
            hits.add(new Hit(x, colTop, colW, panelH, Zone.BLOCK, c, null, 0));

            // header
            boolean settings = cat.options() != null;
            int on = settings ? 1 : 0;
            for (Model.Mod mod : cat.modules()) {
                if (mod.active()) on++;
            }
            double cy = colTop + COL_HEAD / 2;
            double hv = anim("ch:" + c, over(x, colTop, colW, COL_HEAD) ? 1 : 0, 0.08);
            if (hv > 0.01) cg.round(x + 5, colTop + 5, colW - 10, COL_HEAD - 10, 11, alpha(th.hover, hv));
            boolean wide = colW >= 218;
            double tile = 30;
            if (on > 0) cg.gradient(x + 11, cy - tile / 2, tile, tile, 10, th.accentHi, th.accentLo);
            else cg.round(x + 11, cy - tile / 2, tile, tile, 10, th.tile);
            int face = !settings ? iconFor(cat.name()) : st.page.equals("profiles") ? (c == 0 ? Icons.PLUS : Icons.SAVE) : cat.owner() != null ? I_SLIDERS : iconFor(cat.name());
            cg.icon(face, x + 11 + 6, cy - 9, 18, on > 0 ? th.ink(th.accent) : th.accentText);
            String cnt = cat.gallery() ? String.valueOf(model.themes().size()) : settings ? String.valueOf(cat.options().stream().filter(Model.Opt::visible).count()) : on + "/" + cat.modules().size();
            if (cat.about() || settings && st.page.equals("profiles")) cnt = "";
            double cw = cnt.isEmpty() ? -8 : cg.width(cnt, S_SMALL, true) + 14;
            double chevX = x + colW - 14 - 14;
            double pillX = wide ? chevX - 8 - cw : x + colW - 11 - cw;
            double nameX = x + 11 + tile + 10;
            cg.text(fit(cg, cat.name(), pillX - 8 - nameX, S_TITLE, true), nameX, cy, S_TITLE, th.strong, true);
            if (!cnt.isEmpty()) {
                cg.round(pillX, cy - 10, cw, 20, 10, on > 0 ? th.accentSoft : th.hover);
                cg.text(cnt, pillX + 7, cy, S_SMALL, on > 0 ? th.strong : th.dim, true);
            }
            if (wide) cg.icon(open ? Icons.DOWN : Icons.RIGHT, chevX, cy - 7, 14, mix(th.muted, th.strong, hv));
            if (selected(c, "head")) focusRing(cg, x + 4, colTop + 4, colW - 8, COL_HEAD - 8, 12);
            hits.add(new Hit(x, colTop, colW, COL_HEAD, Zone.COLUMN_HEAD, c, null, 0));
            if (!open) continue;
            cg.rect(x + 14, colTop + COL_HEAD - 1, colW - 28, 1, th.line);

            double listTop = colTop + COL_HEAD + 5;
            double c0 = listTop, c1 = listTop + listH;
            cg.clip(x, c0, colW, listH);

            // settings backgrounds
            double rowX = x + 6, rowW = colW - 12 - (scrolls ? 5 : 0);
            int i = 0;
            while (!settings && i < lay.items.size()) {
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
                    cg.round(rowX, by0, rowW, by1 - by0, 11, th.inset);
                    cg.stroke(rowX, by0, rowW, by1 - by0, 11, 1, th.line);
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
                cg.round(x + colW - 7, listTop + 4 + (trackH - thumbH) * clamp(t, 0, 1), 3, thumbH, 1.5, alpha(th.accentText, sb));
            }
        }
    }

    void drawItem(Gfx g, int col, Item it, double x, double y, double w, double c0, double c1) {
        double h = it.height, cy = y + h / 2;
        switch (it.type) {
            case MODULE: {
                Model.Mod mod = it.mod;
                boolean on = mod.active();
                boolean open = mod.id().equals(st.expanded);
                double en = anim("en:" + mod.id(), on ? 1 : 0, 0.12);
                double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
                if (en > 0.01) {
                    g.gradient(x, y, w, h, 11, alpha(th.rowTop, en), alpha(th.rowBottom, en));
                    g.round(x + 1, y + 11, 3, h - 22, 1.5, alpha(th.accentHi, en));
                }
                if (hv > 0.01) g.round(x, y, w, h, 11, alpha(th.hover, hv));
                double dx = x + 18, dr = 4;
                if (en > 0.01) {
                    g.round(dx - dr - 3, cy - dr - 3, 2 * dr + 6, 2 * dr + 6, dr + 3, alpha(th.accent, 0.27 * en));
                    g.round(dx - dr, cy - dr, 2 * dr, 2 * dr, dr, alpha(th.accentText, en));
                }
                if (en < 0.99) g.stroke(dx - dr, cy - dr, 2 * dr, 2 * dr, dr, 1.4, alpha(th.muted, 1 - en));
                double nameX = x + 34;
                double gh0 = overClip(x, y, w, h, c0, c1) ? 1 : 0;
                double nameMax = w - 34 - 38 - (gh0 > 0 || mod.favorite() ? 20 : 0);
                boolean bold = en > 0.5;
                String name = fit(g, mod.title(), nameMax, S_BODY, bold);
                g.text(name, nameX, cy, S_BODY, mix(th.off, th.strong, en), bold);
                double sv = anim("st:" + it.key, mod.favorite() ? 1 : gh0 * 0.4, 0.08);
                if (sv > 0.02) g.icon(Icons.STAR, x + w - 54, cy - 7, 14, alpha(mod.favorite() ? th.accentText : th.muted, sv));
                double gx = x + w - 36;
                double gh = anim("gh:" + it.key, overClip(gx, y, 36, h, c0, c1) ? 1 : 0, 0.08);
                if (open) g.round(gx + 3, cy - 15, 30, 30, 9, th.accentSoft);
                else if (gh > 0.01) g.round(gx + 3, cy - 15, 30, 30, 9, alpha(th.hover, gh));
                g.icon(Icons.SLIDERS, gx + 10, cy - 8, 16, open ? th.strong : mix(th.muted, th.strong, gh));
                if (selected(col, it.key)) focusRing(g, x, y, w, h, 11);
                hit(x, y, w - 36, h, Zone.MODULE, col, it, 0, c0, c1);
                hit(x + w - 58, y, 22, h, Zone.STAR, col, it, 0, c0, c1);
                hit(gx, y, 36, h, Zone.GEAR, col, it, 0, c0, c1);
                break;
            }
            case GROUP:
                g.text(fit(g, it.label.toUpperCase(Locale.ROOT), w - 28, 11, true), x + 14, cy + 2, 11, th.accentText, true);
                break;
            case OPT:
                drawOption(g, col, it, x, y, w, c0, c1);
                break;
            case BIND: {
                boolean waiting = bindingMod != null && bindingMod.id().equals(it.mod.id());
                double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
                if (hv > 0.01) g.round(x + 2, y, w - 4, h, 9, alpha(th.hover, hv));
                g.text("Tugma", x + 14, cy, S_OPT, th.text, false);
                String label = waiting ? "Tugmani bosing" : it.mod.bindText();
                double kw = Math.max(44, g.width(label, S_SMALL, true) + 22);
                double kx = x + w - 14 - kw;
                g.round(kx, cy - 12, kw, 25, 8, waiting ? th.accentLo : th.keyEdge);
                g.round(kx, cy - 12, kw, 22, 8, waiting ? th.accent : mix(th.keyFace, mix(th.keyFace, th.strong, 0.14), hv));
                g.stroke(kx, cy - 12, kw, 25, 8, 1, th.rim);
                g.text(label, kx + (kw - g.width(label, S_SMALL, true)) / 2, cy - 1, S_SMALL, waiting ? th.ink(th.accent) : th.strong, true);
                if (selected(col, it.key)) focusRing(g, x + 2, y, w - 4, h, 9);
                hit(x, y, w, h, Zone.BIND, col, it, 0, c0, c1);
                break;
            }
            case ALL: {
                double hv = anim("hv:" + it.key, overClip(x + 8, y + 4, w - 16, h - 8, c0, c1) ? 1 : 0, 0.08);
                g.round(x + 8, y + 4, w - 16, h - 8, 10, mix(th.control, th.controlHover, hv));
                g.stroke(x + 8, y + 4, w - 16, h - 8, 10, 1, mix(th.controlLine, mix(th.controlLine, th.strong, 0.28), hv));
                g.text("Barcha sozlamalar", x + 20, cy, S_OPT, th.text, false);
                g.icon(Icons.RIGHT, x + w - 36, cy - 7, 14, mix(th.muted, th.strong, hv));
                if (selected(col, it.key)) focusRing(g, x + 8, y + 4, w - 16, h - 8, 10);
                hit(x + 8, y + 4, w - 16, h - 8, Zone.ALL, col, it, 0, c0, c1);
                break;
            }
            case THEME:
                drawTheme(g, col, it, x, y, w, c0, c1);
                break;
            case TEXT:
                for (int i = 0; i < it.lines.size(); i++) g.text(it.lines.get(i), x + 14, y + 15 + i * 18, S_OPT, th.dim, false);
                break;
            case SWITCH:
            case STAR: {
                double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
                if (hv > 0.01) g.round(x + 2, y + 1, w - 4, h - 2, 9, alpha(th.hover, hv));
                g.text(it.label, x + 14, cy, S_OPT, th.text, false);
                boolean on = it.type == Type.SWITCH ? it.mod.active() : it.mod.favorite();
                double sw = anim("sw:" + it.key, on ? 1 : 0, 0.09);
                if (it.type == Type.SWITCH) toggle(g, x + w - 14 - 38, cy, sw);
                else g.icon(Icons.STAR, x + w - 14 - 20, cy - 9, 18, mix(th.controlLine, th.accentText, sw));
                if (selected(col, it.key)) focusRing(g, x + 2, y + 1, w - 4, h - 2, 9);
                hit(x, y, w, h, it.type == Type.SWITCH ? Zone.MODULE : Zone.STAR, col, it, 0, c0, c1);
                break;
            }
            case BACK: {
                double hv = anim("hv:" + it.key, overClip(x + 8, y + 4, w - 16, h - 8, c0, c1) ? 1 : 0, 0.08);
                g.round(x + 8, y + 4, w - 16, h - 8, 10, mix(th.control, th.controlHover, hv));
                g.stroke(x + 8, y + 4, w - 16, h - 8, 10, 1, mix(th.controlLine, mix(th.controlLine, th.strong, 0.28), hv));
                g.icon(Icons.LEFT, x + 18, cy - 7, 14, mix(th.muted, th.strong, hv));
                g.text(it.label, x + 38, cy, S_OPT, th.text, false);
                if (selected(col, it.key)) focusRing(g, x + 8, y + 4, w - 16, h - 8, 10);
                hit(x + 8, y + 4, w - 16, h - 8, Zone.ALL, col, it, 1, c0, c1);
                break;
            }
            case SAMPLE: {
                g.round(x + 4, y + 2, w - 8, h - 4, 10, th.inset);
                List<HudCard.Row> rows = List.of(new HudCard.Row("Joy", "128 64 -32", 0), new HudCard.Row("Holat", "Tayyor", Theme.GOOD));
                double[] size = HudCard.measure(sampleGfx, "Namuna", rows);
                HudCard.draw(sampleGfx, x + (w - size[0]) / 2, y + (h - size[1]) / 2, size, "Namuna", rows);
                break;
            }
            case EMPTY:
                g.text(fit(g, it.label, w - 20, S_OPT, false), x + 14, cy, S_OPT, th.dim, false);
                break;
        }
    }

    void toggle(Gfx g, double sx, double cy, double sw) {
        double tw = 38, tall = 22, sy = cy - tall / 2;
        g.round(sx, sy, tw, tall, 11, th.track);
        if (sw > 0.01) g.gradient(sx, sy, tw, tall, 11, alpha(th.accentHi, sw), alpha(th.accentLo, sw));
        if (sw < 0.99) g.stroke(sx, sy, tw, tall, 11, 1, alpha(th.controlLine, 1 - sw));
        double kx = sx + 3 + sw * (tw - 6 - 16);
        g.round(kx - 0.5, sy + 3.8, 17, 17, 8.5, 0x44000000);
        g.round(kx, sy + 3, 16, 16, 8, mix(th.knob, 0xFFFFFFFF, sw));
    }

    /** Galereyadagi mavzu: o'z ranglarida chizilgan kichik oyna, ostida palitrasi. */
    void drawTheme(Gfx g, int col, Item it, double x, double y, double w, double c0, double c1) {
        Theme.Palette p = it.palette;
        Theme t = Theme.of(p);
        double h = it.height, pad = 4, bx = x + pad, by = y + 2, bw = w - 2 * pad, bh = h - 4;
        boolean on = p.id().equals(model.theme());
        double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08), sel = anim("sel:" + it.key, on ? 1 : 0, 0.12);
        g.gradient(bx, by, bw, bh, 11, t.panelTop, t.panelBottom);
        double strip = 16;
        g.gradient(bx + bw - strip - 5, by + 5, strip, bh - 10, 7, p.backdrop());
        g.stroke(bx + bw - strip - 5, by + 5, strip, bh - 10, 7, 1, t.rim);
        double nx = bx + 11, right = bx + bw - strip - 12;
        String title = fit(g, p.title(), right - nx - 20, S_OPT, true);
        g.text(title, nx, by + bh * 0.30, S_OPT, t.strong, true);
        if (sel > 0.02) g.icon(Icons.CHECK, right - 14, by + bh * 0.30 - 7, 14, alpha(t.accentText, sel));
        int n = p.pills().length;
        double gap = 3, ph = Math.min(13, bh * 0.28), pw = (right - nx - gap * (n - 1)) / n, py = by + bh * 0.72 - ph / 2;
        for (int i = 0; i < n; i++) {
            g.round(nx + i * (pw + gap), py, pw, ph, ph / 2, p.pills()[i]);
            g.stroke(nx + i * (pw + gap), py, pw, ph, ph / 2, 1, t.rim);
        }
        g.stroke(bx, by, bw, bh, 11, 1, mix(th.rim, th.strong, hv * 0.5));
        if (sel > 0.02) g.stroke(bx - 1, by - 1, bw + 2, bh + 2, 12, 2, alpha(th.accentText, sel));
        if (selected(col, it.key)) focusRing(g, bx - 1, by - 1, bw + 2, bh + 2, 12);
        hit(x, y, w, h, Zone.MODULE, col, it, 0, c0, c1);
    }

    /** Tugmani bosadi va uni bir lahza yoritadi. */
    void press(Item it) {
        anims.put("pr:" + it.key, 1.0);
        it.opt.press();
    }

    void drawOption(Gfx g, int col, Item it, double x, double y, double w, double c0, double c1) {
        Model.Opt o = it.opt;
        double h = it.height;
        double left = x + 14, inner = w - 28;
        double hv = anim("hv:" + it.key, overClip(x, y, w, h, c0, c1) ? 1 : 0, 0.08);
        if (hv > 0.01) g.round(x + 2, y + 1, w - 4, h - 2, 9, alpha(th.hover, hv));
        hit(x, y, w, h, Zone.OPT, col, it, 0, c0, c1);
        switch (o.kind()) {
            case BOOL: {
                double cy = y + h / 2;
                String t = fit(g, o.title(), inner - 52, S_OPT, false);
                g.text(t, left, cy, S_OPT, th.text, false);
                mark(g, o, x, cy);
                toggle(g, left + inner - 38, cy, anim("sw:" + it.key, o.bool() ? 1 : 0, 0.09));
                break;
            }
            case NUMBER: {
                double v = dragOpt == o ? dragValue : o.number();
                boolean edit = editOpt == o;
                String value = edit ? editText : o.percent() ? Math.round(v * 100) + "%" : format(v, o.decimals());
                double vw = Math.max(edit ? 40 : 0, g.width(value, S_OPT, true)), ly = y + 16 * dens;
                g.text(fit(g, o.title(), inner - vw - 14, S_OPT, false), left, ly, S_OPT, th.text, false);
                mark(g, o, x, ly);
                boolean over = overClip(left + inner - vw - 7, y + 2, vw + 14, 26 * dens, c0, c1);
                double eh = anim("ve:" + it.key, edit ? 1 : over ? 0.6 : 0, 0.08);
                if (eh > 0.01) {
                    g.round(left + inner - vw - 6, ly - 10, vw + 12, 20, 6, alpha(th.control, eh));
                    g.stroke(left + inner - vw - 6, ly - 10, vw + 12, 20, 6, 1, alpha(edit ? th.accentText : th.controlLine, eh));
                }
                g.text(value, left + inner - g.width(value, S_OPT, true), ly, S_OPT, th.strong, true);
                if (edit && (lastMs / 530) % 2 == 0) g.rect(left + inner + 1, ly - 7, 1.5, 14, th.accentText);
                hit(left + inner - vw - 7, y + 2, vw + 14, 24 * dens, Zone.VALUE, col, it, 0, c0, c1);
                if (o.slider() && o.max() > o.min()) {
                    double t = clamp((v - o.min()) / (o.max() - o.min()), 0, 1);
                    double ty = y + 41 * dens;
                    double kc = left + 8 + (inner - 16) * t;
                    g.round(left, ty - 2.5, inner, 5, 2.5, th.track);
                    g.gradient(left, ty - 2.5, Math.max(5, kc - left), 5, 2.5, th.accentHi, th.accentLo);
                    double std = o.standard();
                    if (o.changed() && !Double.isNaN(std)) g.round(left + 8 + (inner - 16) * clamp((std - o.min()) / (o.max() - o.min()), 0, 1) - 1, ty - 6, 2, 12, 1, th.muted);
                    boolean drag = dragOpt == o;
                    double kr = drag ? 9 : 8;
                    g.round(kc - kr - 0.5, ty - kr + 1.2, 2 * kr + 1, 2 * kr + 1, kr + 0.5, 0x4D000000);
                    g.round(kc - kr, ty - kr, 2 * kr, 2 * kr, kr, 0xFFFFFFFF);
                    g.round(kc - 3, ty - 3, 6, 6, 3, drag ? th.accentLo : th.accent);
                    hit(left - 3, y + 27 * dens, inner + 6, h - 27 * dens, Zone.SLIDER, col, it, 0, c0, c1);
                } else {
                    double bw = (inner - 8) / 2, by = y + 31 * dens, bh = 26;
                    for (int k = 0; k < 2; k++) {
                        double bx = left + k * (bw + 8);
                        boolean hb = overClip(bx, by, bw, bh, c0, c1);
                        double bh2 = anim("nb:" + it.key + k, hb ? 1 : 0, 0.08);
                        g.round(bx, by, bw, bh, 9, mix(th.control, th.controlHover, bh2));
                        g.stroke(bx, by, bw, bh, 9, 1, mix(th.controlLine, mix(th.controlLine, th.strong, 0.28), bh2));
                        g.icon(k == 0 ? Icons.MINUS : Icons.PLUS, bx + bw / 2 - 7, by + bh / 2 - 7, 14, mix(th.off, th.strong, bh2));
                        hit(bx, by, bw, bh, k == 0 ? Zone.MINUS : Zone.PLUS, col, it, 0, c0, c1);
                    }
                }
                break;
            }
            case CHOICE: {
                double ly = y + 16 * dens, fy = y + 31 * dens, fh = 28 * Math.min(1.1, dens);
                g.text(fit(g, o.title(), inner, S_OPT, false), left, ly, S_OPT, th.text, false);
                mark(g, o, x, ly);
                g.round(left, fy, inner, fh, 9, th.control);
                List<String> all = o.choices();
                if (!all.isEmpty() && o.swatch(0) != null) {
                    int at = all.indexOf(o.value());
                    String now = o.value();
                    if (g.width(o.title(), S_OPT, false) + g.width(now, S_SMALL, false) + 10 < inner) g.text(now, left + inner - g.width(now, S_SMALL, false), ly, S_SMALL, th.dim, false);
                    double cell = (inner - 4) / all.size(), d = Math.min(cell - 2.5, fh - 10), pick = anim("sg:" + it.key, Math.max(0, at), 0.07);
                    for (int i = 0; i < all.size(); i++) {
                        double px = left + 2 + i * cell + (cell - d) / 2, py = fy + (fh - d) / 2;
                        g.gradient(px, py, d, d, d / 2, o.swatch(i));
                        if (overClip(left + 2 + i * cell, fy, cell, fh, c0, c1)) g.stroke(px - 1, py - 1, d + 2, d + 2, d / 2 + 1, 1, th.strong);
                        hit(left + 2 + i * cell, fy, cell, fh, Zone.SEGMENT, col, it, i, c0, c1);
                    }
                    double px = left + 2 + pick * cell + (cell - d) / 2, py = fy + (fh - d) / 2;
                    g.stroke(px - 2.5, py - 2.5, d + 5, d + 5, d / 2 + 2.5, 2, th.accentText);
                    g.stroke(left, fy, inner, fh, 9, 1, th.controlLine);
                    break;
                }
                double need = 0;
                for (String c : all) need = Math.max(need, g.width(c, S_SMALL, true) + 10);
                if (all.size() >= 2 && all.size() <= 4 && need * all.size() <= inner - 4) {
                    double seg = (inner - 4) / all.size();
                    double at = anim("sg:" + it.key, Math.max(0, all.indexOf(o.value())), 0.07);
                    g.gradient(left + 2 + at * seg, fy + 2, seg, fh - 4, 7, th.accentHi, th.accentLo);
                    for (int i = 0; i < all.size(); i++) {
                        double near = clamp(1 - Math.abs(at - i), 0, 1);
                        boolean hs = overClip(left + 2 + i * seg, fy, seg, fh, c0, c1);
                        String c = all.get(i);
                        g.text(c, left + 2 + i * seg + (seg - g.width(c, S_SMALL, true)) / 2, fy + fh / 2, S_SMALL, near > 0.5 ? th.ink(th.accent) : hs ? th.strong : th.dim, true);
                        hit(left + 2 + i * seg, fy, seg, fh, Zone.SEGMENT, col, it, i, c0, c1);
                    }
                    g.stroke(left, fy, inner, fh, 9, 1, th.controlLine);
                } else {
                    g.stroke(left, fy, inner, fh, 9, 1, th.controlLine);
                    boolean hl = overClip(left, fy, 40, fh, c0, c1), hr = overClip(left + inner - 40, fy, 40, fh, c0, c1);
                    g.icon(Icons.LEFT, left + 8, fy + fh / 2 - 7, 14, hl ? th.strong : th.muted);
                    g.icon(Icons.RIGHT, left + inner - 22, fy + fh / 2 - 7, 14, hr ? th.strong : th.muted);
                    String s = fit(g, o.value(), inner - 56, S_OPT, true);
                    g.text(s, left + (inner - g.width(s, S_OPT, true)) / 2, fy + fh / 2, S_OPT, th.strong, true);
                    int at = all.indexOf(o.value());
                    if (at >= 0 && all.size() <= 14 && dens >= 1) {
                        double dot = 3, gap = 3, total = all.size() * dot + (all.size() - 1) * gap;
                        for (int i = 0; i < all.size(); i++) g.round(left + (inner - total) / 2 + i * (dot + gap), fy + fh - 5, dot, dot, 1.5, i == at ? th.accentText : th.track);
                    }
                }
                break;
            }
            case COLOR: {
                boolean open = it.key.equals(openColor);
                double cy = y + 20 * dens, sw = 34, sh = 20;
                String hex = o.value();
                double hw = g.width(hex, S_SMALL, false);
                boolean roomy = inner - sw - hw - 22 > g.width(o.title(), S_OPT, false);
                g.text(fit(g, o.title(), inner - sw - 10, S_OPT, false), left, cy, S_OPT, th.text, false);
                if (roomy) g.text(hex, left + inner - sw - 10 - hw, cy, S_SMALL, th.dim, false);
                g.round(left + inner - sw, cy - sh / 2, sw, sh, 8, o.color());
                g.stroke(left + inner - sw, cy - sh / 2, sw, sh, 8, 1, open ? th.accentText : th.rim);
                hit(x, y, w, 40 * dens, Zone.SWATCH, col, it, 0, c0, c1);
                if (!open) break;
                if (Theme.rgb(hsv[0], hsv[1], hsv[2]) != o.color()) {
                    double[] now = Theme.hsv(o.color());
                    if (now[1] < 0.004 || now[2] < 0.004) now[0] = hsv[0];
                    hsv = now;
                }
                double hue = hsv[0], sat = hsv[1], val = hsv[2];
                for (int k = 0; k < 3; k++) {
                    double ry = y + 40 * dens + k * 26, rh = 12, t = k == 0 ? hue / 360 : k == 1 ? sat : val;
                    int channel = k;
                    g.ramp(left, ry + 3, inner, rh, u -> channel == 0 ? Theme.rgb(u * 359.9, 0.85, 1) : channel == 1 ? Theme.rgb(hue, u, Math.max(0.35, val)) : Theme.rgb(hue, sat, u));
                    double kc = left + 6 + (inner - 12) * clamp(t, 0, 1), kr = 8, ky = ry + 3 + rh / 2;
                    g.round(kc - kr - 0.5, ky - kr + 1, 2 * kr + 1, 2 * kr + 1, kr + 0.5, 0x4D000000);
                    g.round(kc - kr, ky - kr, 2 * kr, 2 * kr, kr, 0xFFFFFFFF);
                    g.round(kc - kr + 2.5, ky - kr + 2.5, 2 * kr - 5, 2 * kr - 5, kr - 2.5, k == 0 ? Theme.rgb(hue, 0.85, 1) : o.color());
                    hit(left - 3, ry, inner + 6, 24, Zone.CHANNEL, col, it, k, c0, c1);
                }
                break;
            }
            case ACTION: {
                double push = anim("pr:" + it.key, 0, 0.18);
                double by = y + 4, bh = h - 8;
                double lit = Math.min(1, hv * 0.55 + push);
                int top = mix(th.buttonTop, th.accentHi, lit), bottom = mix(th.buttonBottom, th.accentLo, lit);
                g.gradient(left, by, inner, bh, 9, top, bottom);
                g.stroke(left, by, inner, bh, 9, 1, mix(th.buttonLine, th.accentText, Math.max(hv, push)));
                String s = fit(g, o.title(), inner - 24, S_OPT, true);
                g.text(s, left + (inner - g.width(s, S_OPT, true)) / 2, by + bh / 2, S_OPT, th.ink(mix(top, bottom, 0.5)), true);
                break;
            }
            default: {
                double cy = y + h / 2;
                g.text(fit(g, o.title(), inner - 24, S_OPT, false), left, cy, S_OPT, th.text, false);
                g.icon(Icons.RIGHT, left + inner - 14, cy - 7, 14, mix(th.muted, th.strong, hv));
                break;
            }
        }
        if (selected(col, it.key)) focusRing(g, x + 2, y + 1, w - 4, h - 2, 9);
    }

    /** O'zgartirilgan sozlama oldidagi kichik nuqta. */
    void mark(Gfx g, Model.Opt o, double x, double cy) {
        double v = anim("md:" + System.identityHashCode(o), o.changed() ? 1 : 0, 0.1);
        if (v > 0.01) g.round(x + 5, cy - 2, 4, 4, 2, alpha(th.accentText, v));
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
    void drawStrip(Gfx g, double m, double colBottom) {
        if (!stripMode) return;
        double view = anims.getOrDefault("strip", 0.0);
        double top = colTop - 6, hgt = colBottom - top + 6;
        int bands = 16;
        double fw = 44;
        for (int k = 0; k < bands; k++) {
            double f = 1 - (double) k / bands;
            int a = (int) Math.round(0xB4 * f * f);
            int[] veil = new int[7]; // chet orqa fonning o'z rangiga singib ketadi
            for (int v = 0; v < veil.length; v++) {
                int c = look.backdrop() == Theme.Backdrop.COLOR ? Theme.stop(th.backdrop, (top + hgt * v / (veil.length - 1)) / height) : 0xFF000000;
                veil[v] = a << 24 | c & 0xFFFFFF;
            }
            if (view > 2) g.gradient(k * fw / bands, top, fw / bands, hgt, 0, veil);
            if (view < stripMax - 2) g.gradient(width - (k + 1) * fw / bands, top, fw / bands, hgt, 0, veil);
        }
        double by = (colTop + colBottom) / 2 - 18;
        for (int dir = -1; dir <= 1; dir += 2) {
            if (dir < 0 ? view <= 2 : view >= stripMax - 2) continue;
            double bx = dir < 0 ? 6 : width - 6 - 36;
            boolean hb = over(bx, by, 36, 36);
            double ha = anim("arrow" + dir, hb ? 1 : 0, 0.08);
            g.shadow(bx, by, 36, 36, 18, 8, 0x70000000);
            g.gradient(bx, by, 36, 36, 18, mix(panelTop, th.tipTop, ha), mix(panelBottom, th.tipBottom, ha));
            g.stroke(bx, by, 36, 36, 18, 1, th.rim);
            g.icon(dir < 0 ? Icons.LEFT : Icons.RIGHT, bx + 9, by + 9, 18, mix(th.off, th.strong, ha));
            hits.add(new Hit(bx, by, 36, 36, Zone.STRIP, -1, null, dir));
        }
    }

    List<String[]> hints() {
        List<String[]> h = new ArrayList<>();
        if (bindingMod != null) {
            h.add(new String[] {"Tugma", "yangi bind"});
            h.add(new String[] {"Esc", "Bindni o'chirish"});
            return h;
        }
        if (editOpt != null) {
            h.add(new String[] {"Raqamlar", "Aniq qiymat"});
            h.add(new String[] {"Enter", "Qo'llash"});
            h.add(new String[] {"Esc", "Bekor qilish"});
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
        if (st.page != null) {
            h.add(new String[] {"Chap tugma", "Tanlash"});
            h.add(new String[] {"O'ng tugma", "Asl qiymatga"});
            h.add(new String[] {"Raqamni bosing", "Aniq qiymat"});
            h.add(new String[] {"Strelkalar", "Harakat"});
            h.add(new String[] {"/", "Qidirish"});
            h.add(new String[] {"Esc", "Orqaga"});
            return h;
        }
        h.add(new String[] {"Chap tugma", "Yoqish"});
        h.add(new String[] {"O'ng tugma", "Sozlamalar"});
        h.add(new String[] {"F", "Sevimli"});
        h.add(new String[] {"Strelkalar", "Harakat"});
        h.add(new String[] {"Enter", "Yoqish"});
        h.add(new String[] {"Tab", "Sozlamalar"});
        h.add(new String[] {"/", "Qidirish"});
        h.add(new String[] {"Esc", "Yopish"});
        return h;
    }

    void drawKeyBar(Gfx g0, double m) {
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
            g.round(cx, cy - 11, kw, 23, 7, th.keyEdge);
            g.round(cx, cy - 11, kw, 20, 7, th.keyFace);
            g.text(k[0], cx + 8, cy - 1.5, S_SMALL, th.text, true);
            cx += kw + 8;
            g.text(k[1], cx, cy, S_SMALL, th.off, false);
            cx += g.width(k[1], S_SMALL, false) + 20;
        }
    }

    Hit top(double x, double y) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).has(x, y)) return hits.get(i);
        }
        return null;
    }

    void drawTooltip(Gfx g, long now) {
        Hit hit = top(mouseX, mouseY);
        String desc = null, key = "";
        if (hit != null && hit.item != null && dragOpt == null) {
            key = hit.item.key;
            if (hit.item.type == Type.THEME) desc = hit.item.palette.title() + ": " + hit.item.palette.mood();
            else if (hit.item.type == Type.MODULE) desc = hit.zone == Zone.STAR ? hit.item.mod.favorite() ? "Sevimlilardan olish" : "Sevimli qilish: ustunning tepasida turadi" : hit.item.mod.description();
            else if (hit.item.type == Type.OPT) {
                String was = hit.item.opt.original();
                desc = hit.item.opt.title() + ": " + hit.item.opt.description() + (was.isEmpty() ? "" : ". Asl qiymati: " + was);
            }
        }
        if (!key.equals(hoverKey)) {
            hoverKey = key;
            hoverSince = now;
        }
        if (desc == null || desc.isEmpty() || now - hoverSince < 450) return;

        double size = S_OPT, lineH = 19, maxW = clamp(width * 0.3, 210, 300);
        List<String> lines = wrap(g, desc, maxW, size, 6);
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
        t.gradient(x, y, w, h, 12, th.tipTop, th.tipBottom);
        t.stroke(x, y, w, h, 12, 1, th.rim);
        for (int i = 0; i < lines.size(); i++) t.text(lines.get(i), x + 13, y + 10 + lineH / 2 + i * lineH, size, th.text, false);
        t.layer(0);
    }
}
