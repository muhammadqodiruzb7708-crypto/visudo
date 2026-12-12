package dev.visudo.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;
import org.lwjgl.system.MemoryUtil;

/**
 * Smooth text for the menu. Whole strings are rasterised with stb_truetype (sub-pixel glyph positions, kerning) at the
 * exact size in device pixels, uploaded as a white-on-transparent texture and drawn 1:1, tinted. Nothing is scaled, so
 * the text stays sharp at every window size. If the font files are missing everything falls back to Minecraft's font.
 */
final class SmoothText {
    private static final String NS = "visudo";
    private static SmoothText instance;
    private static boolean tried;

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

    private static final class Entry {
        final Identifier id;
        final int w, h, baseline;

        Entry(Identifier id, int w, int h, int baseline) {
            this.id = id;
            this.w = w;
            this.h = h;
            this.baseline = baseline;
        }
    }

    private final Face regular, bold;
    private final Map<String, Double> widths = new HashMap<>();
    private final Map<String, Entry> cache = new LinkedHashMap<>(256, 0.75f, true);
    private final int[] gamma = new int[256];
    private int counter;

    private SmoothText(Face regular, Face bold) {
        this.regular = regular;
        this.bold = bold;
        for (int i = 0; i < 256; i++) gamma[i] = (int) Math.round(255.0 * Math.pow(i / 255.0, 0.80));
    }

    /** The shared instance, or null when the fonts are not in the jar. */
    static SmoothText get() {
        if (!tried) {
            tried = true;
            try {
                Face r = load("fonts/Fira-Medium.ttf");
                Face b = load("fonts/Fira-SemiBold.ttf");
                if (r != null) instance = new SmoothText(r, b != null ? b : r);
            } catch (Throwable t) {
                instance = null;
            }
        }
        return instance;
    }

    private static Face load(String path) throws Exception {
        Identifier id = Identifier.fromNamespaceAndPath(NS, path);
        Resource res = Minecraft.getInstance().getResourceManager().getResource(id).orElse(null);
        if (res == null) return null;
        try (InputStream in = res.open()) {
            return new Face(in.readAllBytes());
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
    double width(String s, double px, boolean b) {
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

    private Entry build(String s, double px, boolean b) {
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
        NativeImage img = new NativeImage(w, h, true);
        for (int yy = 0; yy < h; yy++) {
            for (int xx = 0; xx < w; xx++) {
                int a = gamma[cov[yy * w + xx]];
                img.setPixel(xx, yy, (a << 24) | 0x00FFFFFF);
            }
        }
        DynamicTexture tex = new DynamicTexture(() -> "visudo-text", img);
        tex.upload();
        Identifier id = Identifier.fromNamespaceAndPath(NS, "dyn/t" + (counter++));
        Minecraft.getInstance().getTextureManager().register(id, tex);
        return new Entry(id, w, h, baseline);
    }

    private void trim() {
        if (cache.size() <= 700) return;
        TextureManager tm = Minecraft.getInstance().getTextureManager();
        Iterator<Map.Entry<String, Entry>> it = cache.entrySet().iterator();
        int drop = cache.size() - 560;
        while (drop-- > 0 && it.hasNext()) {
            tm.release(it.next().getValue().id);
            it.remove();
        }
    }

    /** Draws a string with its left edge at x and its baseline at baselineY (device pixels, pose already 1:1). */
    boolean draw(GuiGraphics g, String s, int x, int baselineY, double px, boolean b, int argb) {
        if (s.isEmpty()) return true;
        px = quant(px);
        String key = (b ? "B" : "R") + px + "|" + s;
        Entry e = cache.get(key);
        try {
            if (e == null) {
                e = build(s, px, b);
                cache.put(key, e);
                trim();
            }
        } catch (Throwable t) {
            return false;
        }
        g.blit(RenderPipelines.GUI_TEXTURED, e.id, x - 2, baselineY - e.baseline, 0f, 0f, e.w, e.h, e.w, e.h, e.w, e.h, argb);
        return true;
    }
}
