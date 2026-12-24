package dev.visudo.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.visudo.menu.Canvas;
import dev.visudo.menu.CanvasGfx;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/**
 * Holds the pixel canvas the menu is composed into and shows it in the game as one texture, drawn 1:1 in device
 * pixels. The texture is only written again when the picture changed.
 */
final class MenuCanvas {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("visudo", "dyn/menu");
    private static final int[] LOGO_SIZES = {32, 48, 64, 96, 128};
    private static MenuCanvas instance;

    final Canvas canvas = new Canvas();
    /** Fingerprint and dim colours of the picture now in the texture. */
    long key;
    int scrimTop, scrimBottom;
    private DynamicTexture texture;
    private int texW, texH;
    private final Map<Integer, int[]> logos = new HashMap<>();

    static MenuCanvas get() {
        if (instance == null) instance = new MenuCanvas();
        return instance;
    }

    /** The logo scaled to d x d pixels, or null when the pictures are not in the jar. */
    final CanvasGfx.LogoSource logoSource = this::logo;

    private int[] logo(int d) {
        int[] cached = logos.get(d);
        if (cached != null) return cached.length == 0 ? null : cached;
        int pick = LOGO_SIZES[LOGO_SIZES.length - 1];
        for (int s : LOGO_SIZES) {
            if (s >= d) {
                pick = s;
                break;
            }
        }
        int[] out = new int[0];
        try (InputStream in = MenuCanvas.class.getClassLoader().getResourceAsStream("assets/visudo/textures/gui/logo_" + pick + ".png")) {
            if (in != null) {
                try (NativeImage img = NativeImage.read(in)) {
                    int[] abgr = img.getPixelsABGR();
                    int[] argb = new int[abgr.length];
                    for (int i = 0; i < abgr.length; i++) {
                        int p = abgr[i];
                        argb[i] = (p & 0xFF00FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16);
                    }
                    out = Canvas.resize(argb, img.getWidth(), img.getHeight(), d);
                }
            }
        } catch (Throwable t) {
            out = new int[0];
        }
        if (logos.size() > 16) logos.clear();
        logos.put(d, out);
        return out.length == 0 ? null : out;
    }

    private static int roundUp(int v) {
        return Math.max(128, (v + 127) / 128 * 128);
    }

    private void ensureTexture(int w, int h) {
        if (texture != null && texW >= w && texH >= h) return;
        TextureManager tm = Minecraft.getInstance().getTextureManager();
        int nw = Math.max(texW, roundUp(w)), nh = Math.max(texH, roundUp(h));
        if (texture != null) tm.release(TEXTURE);
        texture = new DynamicTexture(() -> "visudo-menu", nw, nh, true);
        tm.register(TEXTURE, texture);
        texW = nw;
        texH = nh;
    }

    /** Copies what was just painted on the canvas into the texture. */
    void upload() {
        int[] d = canvas.dirty();
        if (d == null) return;
        int rw = d[2] - d[0], rh = d[3] - d[1];
        ensureTexture(rw, rh);
        NativeImage img = texture.getPixels();
        IntBuffer buf = MemoryUtil.memIntBuffer(img.getPointer(), texW * texH);
        int[] px = canvas.px;
        for (int y = 0; y < rh; y++) {
            int src = (d[1] + y) * canvas.w + d[0];
            int dst = y * texW;
            for (int x = 0; x < rw; x++) {
                int a = Canvas.straight(px[src + x]);
                buf.put(dst + x, (a & 0xFF00FF00) | ((a >> 16) & 0xFF) | ((a & 0xFF) << 16));
            }
        }
        texture.upload();
    }

    /**
     * Draws the menu picture, faded to {@code alpha}. The pose must already be scaled so that one unit is one device
     * pixel.
     */
    void present(GuiGraphics g, double alpha) {
        int[] d = canvas.dirty();
        if (d == null || texture == null) return;
        int rw = d[2] - d[0], rh = d[3] - d[1];
        int tint = ((int) Math.round(alpha * 255) << 24) | 0xFFFFFF;
        g.blit(RenderPipelines.GUI_TEXTURED, TEXTURE, d[0], d[1], 0f, 0f, rw, rh, rw, rh, texW, texH, tint);
    }
}
