package dev.visudo.menu;

import java.util.List;
import java.util.Locale;

/**
 * Menyu, ekrandagi kartalar va veb-panelning ranglari. Bitta palitradan (fon, urg'u, ikkinchi rang) hamma yordamchi ranglar
 * hisoblab chiqariladi: chegara, hoshiya, o'chiq matn, urg'u ustidagi matn. Shuning uchun istalgan rang tanlansa ham, yozuv o'qiladi.
 * Minecraft sinflaridan xoli.
 */
public final class Theme {
    /**
     * Tayyor palitra. {@code backdrop} - menyu orqasidagi gradient (tepadan pastga), {@code pills} - tanlash oynasidagi namuna,
     * {@code hi}/{@code lo} - urg'u gradienti.
     */
    public record Palette(String id, String title, String mood, int[] backdrop, int[] pills, int panelTop, int panelBottom, int hi, int lo, int second) {
        /** Maxsus palitraning ulashish kodi. */
        public String code() {
            return String.format(Locale.ROOT, "VT1-%06X-%06X-%06X-%06X-%06X", panelTop & 0xFFFFFF, panelBottom & 0xFFFFFF, hi & 0xFFFFFF, lo & 0xFFFFFF, second & 0xFFFFFF);
        }
    }

    private static int[] c(int... rgb) {
        int[] out = new int[rgb.length];
        for (int i = 0; i < rgb.length; i++) out[i] = 0xFF000000 | rgb[i];
        return out;
    }

    private static Palette p(String id, String title, String mood, int[] backdrop, int[] pills, int top, int bottom, int hi, int lo, int second) {
        return new Palette(id, title, mood, backdrop, pills, 0xFF000000 | top, 0xFF000000 | bottom, 0xFF000000 | hi, 0xFF000000 | lo, 0xFF000000 | second);
    }

    public static final Palette VISUDO = p("visudo", "Visudo", "Asl binafsha", c(0x0B0A1A, 0x17153A, 0x050410), c(0x12111F, 0x1D1C33, 0x5547E8, 0x7468FF, 0x9C92FF, 0xB9B2FF), 0x1D1C33, 0x12111F, 0x9C92FF, 0x5547E8, 0x4DD0E1);
    public static final List<Palette> ALL = List.of(VISUDO,
        p("shafaq", "Shafaq", "Botayotgan quyosh", c(0x221820, 0x45141B, 0xA42527, 0xFE8492, 0x5196CE, 0x262F45), c(0x262F45, 0x5196CE, 0xFE8492, 0xA42527, 0x45141B, 0x221820), 0x262F45, 0x221820, 0xFE8492, 0xA42527, 0x5196CE),
        p("tong", "Tong", "Sokin pushti va ko'k", c(0x0F1F2F, 0x26425A, 0x86A8CF, 0xE1CBD7, 0xC38EB4, 0x0D1A4A), c(0x0D1A4A, 0xC38EB4, 0xE1CBD7, 0x86A8CF, 0x26425A, 0x0F1F2F), 0x223A52, 0x0F1F2F, 0xC38EB4, 0x86A8CF, 0xE1CBD7),
        p("olov", "Olov", "Shaftoli va qizil", c(0x541A2E, 0xB51A2B, 0xFFA586, 0x384358, 0x242F49, 0x161E2F), c(0x161E2F, 0x242F49, 0x384358, 0xFFA586, 0xB51A2B, 0x541A2E), 0x242F49, 0x161E2F, 0xFFA586, 0xB51A2B, 0x7C93C4),
        p("ormon", "O'rmon", "Chuqur yashil", c(0xDAF1DE, 0x8EB69B, 0x235347, 0x163832, 0x0B2B26, 0x051F20), c(0x051F20, 0x0B2B26, 0x163832, 0x235347, 0x8EB69B, 0xDAF1DE), 0x163832, 0x051F20, 0x8EB69B, 0x235347, 0xDAF1DE),
        p("grafit", "Grafit", "Rangsiz, jiddiy", c(0x9A9AA6, 0x63636E, 0x3E3E45, 0x232327, 0x0E0E10), c(0x0E0E10, 0x232327, 0x3E3E45, 0x63636E, 0x9A9AA6, 0xC9C9D2, 0xF2F2F5), 0x232327, 0x0E0E10, 0xF2F2F5, 0x9A9AA6, 0xC9C9D2),
        p("lavanda", "Lavanda", "Yorug' mavzu", c(0xF5EBFA, 0xE7DBEF, 0xA56ABD, 0x6E3482, 0x49225B), c(0x49225B, 0x6E3482, 0xA56ABD, 0xE7DBEF, 0xF5EBFA), 0xF5EBFA, 0xE7DBEF, 0xA56ABD, 0x6E3482, 0x49225B),
        p("ametist", "Ametist", "Neon binafsha", c(0x0B0720, 0x25134D, 0x6A2FC8, 0x25134D, 0x0B0720), c(0x0B0720, 0x25134D, 0x6A2FC8, 0x9D71E8, 0xD1B8FF, 0xF2E9FF), 0x25134D, 0x0B0720, 0x9D71E8, 0x6A2FC8, 0xD1B8FF),
        p("yoqut", "Yoqut", "To'q qizil shoyi", c(0x730C1E, 0x480415, 0x210207, 0x140F17), c(0x730C1E, 0x480415, 0x210207, 0x140F17), 0x480415, 0x140F17, 0xC22340, 0x730C1E, 0xE4677F),
        p("anor", "Anor", "Vino va pushti", c(0xE4677F, 0x921733, 0x5C0F21, 0x2B0710), c(0x2B0710, 0x5C0F21, 0x921733, 0xC82A4C, 0xE4677F, 0xF2A9B7, 0xFCE3E8), 0x4A0D1C, 0x2B0710, 0xE4677F, 0x921733, 0xF2A9B7),
        p("tokio", "Tokio tuni", "Neon pushti", c(0x050308, 0x130F40, 0x5B2A86, 0xC724B1, 0x130F40, 0x050308), c(0x130F40, 0x5B2A86, 0xC724B1, 0xFF7EE3), 0x1C1450, 0x0A0720, 0xFF7EE3, 0xC724B1, 0x8F6BFF));

    public static Palette palette(String id) {
        for (Palette p : ALL) if (p.id.equals(id)) return p;
        return VISUDO;
    }

    /** O'z ranglaringizdan palitra: qolgani (orqa fon, namuna) shulardan yasaladi. */
    public static Palette custom(int panel, int hi, int lo, int second) {
        int top = panel | 0xFF000000, bottom = light(top) ? mix(top, 0xFF000000 | hi, 0.12) : mix(top, 0xFF000000, 0.45);
        return p("maxsus", "Maxsus", "O'zingiz tanlagan", new int[] {bottom, top, lo | 0xFF000000, hi | 0xFF000000, top, bottom}, new int[] {bottom, top, lo | 0xFF000000, hi | 0xFF000000, second | 0xFF000000}, top, bottom, hi, lo, second);
    }

    /** {@link Palette#code} ni o'qiydi; noto'g'ri bo'lsa null. */
    public static int[] decode(String code) {
        String[] w = code == null ? new String[0] : code.trim().toUpperCase(Locale.ROOT).split("-");
        if (w.length != 6 || !w[0].equals("VT1")) return null;
        int[] out = new int[5];
        for (int i = 0; i < 5; i++) {
            if (!w[i + 1].matches("[0-9A-F]{6}")) return null;
            out[i] = 0xFF000000 | Integer.parseInt(w[i + 1], 16);
        }
        return out;
    }

    // ---- shakl sozlamalari ----

    public enum Backdrop {COLOR, DIM, CLEAR}

    /** Ranglardan tashqari hamma narsa. {@code hud*} - o'yin ekranidagi kartalar uchun alohida. */
    public record Look(double opacity, double round, double shadow, double density, double scale, double speed, Backdrop backdrop, double backdropAlpha, double hudOpacity, double hudScale, double hudRound,
                       boolean hudShadow) {
        public static final Look DEFAULT = new Look(0.96, 1, 1, 1, 1, 1, Backdrop.COLOR, 0.82, 0.94, 1, 1, true);
    }

    private static final java.util.Map<Palette, Theme> PREVIEW = new java.util.concurrent.ConcurrentHashMap<>();

    /** Palitraning tayyor ranglari (galereyada ko'rsatish uchun). */
    public static Theme of(Palette p) {
        if (PREVIEW.size() > 40) PREVIEW.clear();
        return PREVIEW.computeIfAbsent(p, q -> new Theme(q.panelTop, q.panelBottom, q.hi, q.lo, q.second, q.backdrop));
    }

    private static volatile Theme now = new Theme(VISUDO.panelTop, VISUDO.panelBottom, VISUDO.hi, VISUDO.lo, VISUDO.second, VISUDO.backdrop);
    private static volatile Palette chosen = VISUDO;
    private static volatile Look look = Look.DEFAULT;
    private static Theme from = now;
    private static long changedAt;

    /** Mavzuni almashtiradi; ranglar bir zumda emas, sekin oqib o'tadi. */
    public static void set(Palette p, long timeMs) {
        if (p.equals(chosen) || same(p, chosen)) return;
        from = at(timeMs);
        chosen = p;
        changedAt = timeMs;
        now = new Theme(p.panelTop, p.panelBottom, p.hi, p.lo, p.second, p.backdrop);
    }

    private static boolean same(Palette a, Palette b) {
        return a.id.equals(b.id) && a.panelTop == b.panelTop && a.panelBottom == b.panelBottom && a.hi == b.hi && a.lo == b.lo && a.second == b.second;
    }

    public static void set(Look l) {
        look = l;
    }

    public static Look look() {
        return look;
    }

    public static Palette chosen() {
        return chosen;
    }

    /** Shu lahzadagi ranglar (almashish davom etayotgan bo'lsa, oraliq holati). */
    public static Theme at(long timeMs) {
        double t = look.speed <= 0 ? 1 : (timeMs - changedAt) * look.speed / 420.0;
        if (t >= 1 || t < 0) return now;
        t = t * t * (3 - 2 * t);
        Theme a = from, b = now;
        int n = Math.max(a.backdrop.length, b.backdrop.length);
        int[] back = new int[n];
        for (int i = 0; i < n; i++) back[i] = mix(stop(a.backdrop, i / (n - 1.0)), stop(b.backdrop, i / (n - 1.0)), t);
        return new Theme(mix(a.panelTop, b.panelTop, t), mix(a.panelBottom, b.panelBottom, t), mix(a.accentHi, b.accentHi, t), mix(a.accentLo, b.accentLo, t), mix(a.second, b.second, t), back);
    }

    /** O'yin ekranidagi kartalar uchun: vaqtni o'zi oladi. */
    public static Theme now() {
        return at(System.currentTimeMillis());
    }

    // ---- hisoblangan ranglar ----

    public final boolean light;
    public final int panelTop, panelBottom, accentHi, accentLo, second;
    public final int[] backdrop;
    /** Matnlar: asosiy, kuchli (sarlavha), xira, o'chiq modul nomi, juda xira. */
    public final int text, strong, dim, off, muted;
    /** Urg'u: to'liq, matn uchun yorqinrog'i, uning ustidagi yozuv, yumshoq fon. */
    public final int accent, accentText, onAccent, accentSoft;
    public final int rim, line, hover, control, controlLine, controlHover, track, inset, keyFace, keyEdge, tile, rowTop, rowBottom, tipTop, tipBottom, buttonTop, buttonBottom, buttonLine, knob;
    public static final int GOOD = 0xFF7BD88F, WARN = 0xFFFFD84A, BAD = 0xFFFF7B7B;

    private Theme(int panelTop, int panelBottom, int hi, int lo, int second, int[] backdrop) {
        this.panelTop = panelTop;
        this.panelBottom = panelBottom;
        this.accentHi = hi;
        this.accentLo = lo;
        this.second = second;
        this.backdrop = backdrop;
        int mid = mix(panelTop, panelBottom, 0.5);
        light = light(mid);
        int ink = light ? 0xFF000000 : 0xFFFFFFFF;
        accent = mix(hi, lo, 0.45);
        strong = light ? mix(accent, ink, 0.82) : 0xFFFFFFFF;
        text = readable(mix(strong, accent, light ? 0.10 : 0.05), mid, 9, ink);
        off = readable(mix(strong, mid, 0.18), mid, 6.5, ink);
        dim = readable(mix(strong, mid, 0.34), mid, 4.8, ink);
        muted = readable(mix(strong, mid, 0.46), mid, 3.6, ink);
        accentText = readable(light ? lo : hi, mid, 4.6, ink);
        onAccent = contrast(0xFFFFFFFF, accent) >= 3.1 ? 0xFFFFFFFF : mix(accent, 0xFF000000, 0.86);
        accentSoft = alpha(accent, light ? 0.26 : 0.34);
        rim = alpha(ink, light ? 0.16 : 0.17);
        line = alpha(ink, 0.10);
        hover = alpha(ink, light ? 0.06 : 0.08);
        control = light ? mix(mid, 0xFFFFFFFF, 0.62) : mix(panelBottom, 0xFF000000, 0.16);
        controlLine = mix(mid, ink, light ? 0.22 : 0.20);
        controlHover = mix(control, light ? accent : 0xFFFFFFFF, light ? 0.14 : 0.09);
        track = mix(mid, ink, light ? 0.16 : 0.13);
        inset = light ? alpha(0xFFFFFFFF, 0.42) : alpha(mix(panelBottom, 0xFF000000, 0.55), 0.46);
        keyFace = mix(mid, ink, light ? 0.06 : 0.16);
        keyEdge = mix(mid, 0xFF000000, light ? 0.26 : 0.30);
        tile = mix(mid, light ? accent : 0xFFFFFFFF, light ? 0.16 : 0.09);
        rowTop = alpha(accent, light ? 0.34 : 0.50);
        rowBottom = alpha(lo, light ? 0.24 : 0.36);
        tipTop = mix(panelTop, ink, light ? 0.0 : 0.09);
        tipBottom = mix(panelBottom, ink, light ? 0.0 : 0.06);
        buttonTop = mix(mid, accent, light ? 0.20 : 0.24);
        buttonBottom = mix(mid, lo, light ? 0.24 : 0.26);
        buttonLine = mix(mid, accent, 0.52);
        knob = light ? 0xFFFFFFFF : mix(0xFFFFFFFF, mid, 0.14);
    }

    /** {@code on} fon ustidagi yozuv: oddiy sarlavha rangi yoki urg'u ustidagisi, qaysi biri yaxshi o'qilsa. */
    public int ink(int on) {
        return contrast(strong, on) >= contrast(onAccent, on) ? strong : onAccent;
    }

    // ---- rang matematikasi ----

    public static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = a >>> sh & 255, y = b >>> sh & 255;
            out |= ((int) Math.round(x + (y - x) * t) & 255) << sh;
        }
        return out;
    }

    public static int alpha(int argb, double f) {
        return (int) Math.round((argb >>> 24) * Math.max(0, Math.min(1, f))) << 24 | argb & 0xFFFFFF;
    }

    private static double lum(int argb) {
        double s = 0;
        double[] k = {0.0722, 0.7152, 0.2126};
        for (int i = 0; i < 3; i++) {
            double v = (argb >>> i * 8 & 255) / 255.0;
            s += k[i] * (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
        }
        return s;
    }

    /** WCAG kontrasti: 1 - bir xil, 21 - oq va qora. */
    public static double contrast(int a, int b) {
        double x = lum(a), y = lum(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    static boolean light(int argb) {
        return lum(argb) > 0.32;
    }

    /** Rangni fonda o'qiladigan bo'lguncha {@code ink} tomonga siljitadi. */
    static int readable(int color, int on, double want, int ink) {
        for (int i = 0; i <= 20; i++) {
            int c = mix(color, ink, i / 20.0);
            if (contrast(c, on) >= want) return c;
        }
        return ink;
    }

    /** Gradientning {@code t} (0..1) nuqtasidagi rangi. */
    static int stop(int[] s, double t) {
        if (s.length == 1) return s[0];
        double p = Math.max(0, Math.min(1, t)) * (s.length - 1);
        int i = Math.min(s.length - 2, (int) p);
        return mix(s[i], s[i + 1], p - i);
    }

    /** {tus 0..360, to'yinganlik 0..1, yorug'lik 0..1} */
    public static double[] hsv(int argb) {
        double r = (argb >> 16 & 255) / 255.0, g = (argb >> 8 & 255) / 255.0, b = (argb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min, h = 0;
        if (d > 0) h = max == r ? 60 * (((g - b) / d + 6) % 6) : max == g ? 60 * ((b - r) / d + 2) : 60 * ((r - g) / d + 4);
        return new double[] {h, max == 0 ? 0 : d / max, max};
    }

    public static int rgb(double h, double s, double v) {
        h = ((h % 360) + 360) % 360;
        double c = v * s, x = c * (1 - Math.abs(h / 60 % 2 - 1)), m = v - c;
        double[] q = h < 60 ? new double[] {c, x, 0} : h < 120 ? new double[] {x, c, 0} : h < 180 ? new double[] {0, c, x} : h < 240 ? new double[] {0, x, c} : h < 300 ? new double[] {x, 0, c} : new double[] {c, 0, x};
        return 0xFF000000 | (int) Math.round((q[0] + m) * 255) << 16 | (int) Math.round((q[1] + m) * 255) << 8 | (int) Math.round((q[2] + m) * 255);
    }

    /** Uyg'un tasodifiy ranglar: {fon, urg'u, ikkinchi uch, qo'shimcha}. */
    public static int[] random(java.util.Random r) {
        double h = r.nextDouble() * 360, turn = new double[] {28, -28, 150, 180, 210}[r.nextInt(5)];
        boolean light = r.nextInt(6) == 0;
        int panel = light ? rgb(h, 0.06 + r.nextDouble() * 0.05, 0.96) : rgb(h, 0.35 + r.nextDouble() * 0.3, 0.17 + r.nextDouble() * 0.09);
        double a = h + turn;
        return new int[] {panel, rgb(a, 0.45 + r.nextDouble() * 0.2, light ? 0.78 : 0.98), rgb(a - 14, 0.72 + r.nextDouble() * 0.2, light ? 0.55 : 0.72), rgb(h + 180, 0.4, light ? 0.5 : 0.9)};
    }

    /** Veb-panel uchun: CSS o'zgaruvchilari. */
    public com.google.gson.JsonObject css() {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        String[] k = {"bg", "surface", "surface-2", "text", "dim", "accent", "accent-strong", "on-accent", "second"};
        int[] v = {light ? mix(panelBottom, 0xFFFFFFFF, 0.25) : mix(panelBottom, 0xFF000000, 0.35), panelBottom, mix(panelTop, panelBottom, 0.25), text, dim, light ? accentLo : accentText, accent, onAccent, second};
        for (int i = 0; i < k.length; i++) o.addProperty(k[i], String.format(Locale.ROOT, "#%06x", v[i] & 0xFFFFFF));
        String[] st = {"ok", "warn", "bad"};
        int[] sv = {GOOD, WARN, BAD};
        for (int i = 0; i < 3; i++) o.addProperty(st[i], String.format(Locale.ROOT, "#%06x", (light ? readable(sv[i], panelBottom, 4.2, 0xFF000000) : sv[i]) & 0xFFFFFF));
        o.addProperty("line", light ? "rgba(0,0,0,.14)" : "rgba(255,255,255,.10)");
        o.addProperty("glass", String.format(Locale.ROOT, "rgba(%d,%d,%d,.88)", panelBottom >> 16 & 255, panelBottom >> 8 & 255, panelBottom & 255));
        o.addProperty("scheme", light ? "light" : "dark");
        return o;
    }
}
