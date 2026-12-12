package dev.visudo.client.gui;

import dev.visudo.menu.CanvasGfx;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryUtil;

/**
 * Smooth text for the menu. Whole strings are rasterised with stb_truetype (sub-pixel glyph positions) at the exact size
 * in device pixels into coverage masks, which the menu canvas composes. Nothing is scaled, so the text stays sharp at
 * every window size. The fonts are read straight from the mod jar (the game's resource ids may not contain capitals).
 */
final class SmoothText implements CanvasGfx.Text {
    private static final String DIR = "assets/visudo/fonts/";
    private static SmoothText instance;
    private static boolean tried;
    private static String error = "";

    private static final class Face {
        final ByteBuffer data;
        final STBTTFontinfo info;
        final int ascent, descent;

        Face(byte[] bytes) {
            data = MemoryUtil.memAlloc(bytes.length);
            data.put(bytes).flip();
            info = STBTTFontinfo.create();
            if (!STBTruetype.stbtt_InitFont(info, data)) throw new IllegalStateException("bad font");
            int[] a = new int[1], d = new int[1], g = new int[1];
            STBTruetype.stbtt_GetFontVMetrics(info, a, d, g);
            ascent = a[0];
            descent = d[0];
        }
    }

    private final Face regular, bold;
    private final Map<String, Double> widths = new HashMap<>();
    private final Map<String, CanvasGfx.Mask> cache = new LinkedHashMap<>(256, 0.75f, true);
    private final int[] gamma = new int[256];

    private SmoothText(Face regular, Face bold) {
        this.regular = regular;
        this.bold = bold;
        for (int i = 0; i < 256; i++) gamma[i] = (int) Math.round(255.0 * Math.pow(i / 255.0, 0.80));
    }

    /** The shared instance, or null when the fonts could not be loaded (see {@link #error()}). */
    static SmoothText get() {
        if (!tried) {
            tried = true;
            try {
                Face r = load("Fira-Medium.ttf");
                Face b = load("Fira-SemiBold.ttf");
                if (r == null) error = "font file not found in the jar: " + DIR + "Fira-Medium.ttf";
                else instance = new SmoothText(r, b != null ? b : r);
            } catch (Throwable t) {
                error = t.toString();
                t.printStackTrace();
                instance = null;
            }
            System.out.println("VISUDO-TEXT font " + (instance != null ? "loaded" : "FAILED: " + error));
        }
        return instance;
    }

    static String error() {
        return error;
    }

    private static Face load(String name) throws IOException {
        ClassLoader cl = SmoothText.class.getClassLoader();
        try (InputStream in = cl.getResourceAsStream(DIR + name)) {
            return in == null ? null : new Face(in.readAllBytes());
        }
    }

    private Face face(boolean b) {
        return b ? bold : regular;
    }

    private static float scaleOf(Face f, double px) {
        return STBTruetype.stbtt_ScaleForMappingEmToPixels(f.info, (float) px);
    }

    private static double advance(Face f, int cp, int next, float scale) {
        int[] adv = new int[1], lsb = new int[1];
        STBTruetype.stbtt_GetCodepointHMetrics(f.info, cp, adv, lsb);
        double a = adv[0];
        if (next >= 0) a += STBTruetype.stbtt_GetCodepointKernAdvance(f.info, cp, next);
        return a * scale;
    }

    private static double measure(Face f, String s, float scale) {
        int[] cps = s.codePoints().toArray();
        double pen = 0;
        for (int i = 0; i < cps.length; i++) pen += advance(f, cps[i], i + 1 < cps.length ? cps[i + 1] : -1, scale);
        return pen;
    }

    private static double quant(double px) {
        return Math.round(px * 4) / 4.0;
    }

    /** Width in device pixels. */
    @Override
    public double width(String s, double px, boolean b) {
        px = quant(px);
        String key = (b ? "B" : "R") + px + "|" + s;
        Double w = widths.get(key);
        if (w == null) {
            Face f = face(b);
            w = measure(f, s, scaleOf(f, px));
            if (widths.size() > 4000) widths.clear();
            widths.put(key, w);
        }
        return w;
    }

    private CanvasGfx.Mask build(String s, double px, boolean b) {
        Face f = face(b);
        float scale = scaleOf(f, px);
        int pad = 2;
        int asc = (int) Math.ceil(f.ascent * scale), desc = (int) Math.ceil(-f.descent * scale);
        int w = (int) Math.ceil(measure(f, s, scale)) + 2 * pad + 2;
        int h = asc + desc + 2 * pad;
        int baseline = pad + asc;
        int[] cov = new int[w * h];
        int[] cps = s.codePoints().toArray();
        int[] x0 = new int[1], y0 = new int[1], x1 = new int[1], y1 = new int[1];
        double pen = pad;
        for (int i = 0; i < cps.length; i++) {
            int cp = cps[i];
            int ix = (int) Math.floor(pen);
            float frac = (float) (pen - ix);
            STBTruetype.stbtt_GetCodepointBitmapBoxSubpixel(f.info, cp, scale, scale, frac, 0f, x0, y0, x1, y1);
            int gw = x1[0] - x0[0], gh = y1[0] - y0[0];
            if (gw > 0 && gh > 0) {
                ByteBuffer bmp = MemoryUtil.memCalloc(gw * gh);
                try {
                    STBTruetype.stbtt_MakeCodepointBitmapSubpixel(f.info, bmp, gw, gh, gw, scale, scale, frac, 0f, cp);
                    for (int yy = 0; yy < gh; yy++) {
                        int ty = baseline + y0[0] + yy;
                        if (ty < 0 || ty >= h) continue;
                        for (int xx = 0; xx < gw; xx++) {
                            int tx = ix + x0[0] + xx;
                            if (tx < 0 || tx >= w) continue;
                            int v = bmp.get(yy * gw + xx) & 255;
                            int idx = ty * w + tx;
                            cov[idx] = Math.min(255, cov[idx] + v);
                        }
                    }
                } finally {
                    MemoryUtil.memFree(bmp);
                }
            }
            pen += advance(f, cp, i + 1 < cps.length ? cps[i + 1] : -1, scale);
        }
        byte[] mask = new byte[w * h];
        for (int i = 0; i < mask.length; i++) mask[i] = (byte) gamma[cov[i]];
        return new CanvasGfx.Mask(mask, w, h, baseline, pad);
    }

    /** The rendered string, or null if it cannot be drawn. */
    @Override
    public CanvasGfx.Mask mask(String s, double px, boolean b) {
        if (s.isEmpty()) return null;
        px = quant(px);
        String key = (b ? "B" : "R") + px + "|" + s;
        CanvasGfx.Mask m = cache.get(key);
        if (m == null) {
            try {
                m = build(s, px, b);
            } catch (Throwable t) {
                return null;
            }
            cache.put(key, m);
            if (cache.size() > 1500) {
                java.util.Iterator<Map.Entry<String, CanvasGfx.Mask>> it = cache.entrySet().iterator();
                int drop = cache.size() - 1100;
                while (drop-- > 0 && it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
        }
        return m;
    }
}
