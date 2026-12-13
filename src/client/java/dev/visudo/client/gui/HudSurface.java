package dev.visudo.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import dev.visudo.menu.Canvas;
import dev.visudo.menu.CanvasGfx;
import java.nio.IntBuffer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryUtil;

/**
 * One small picture on the game screen (a card, the compass). It is composed in software at device resolution, like the
 * menu, and drawn 1:1. Every element owns its texture: the game draws late, so two elements must not share one.
 */
final class HudSurface {
    private final Identifier id;
    private final String label;
    private final Canvas canvas = new Canvas();
    private DynamicTexture texture;
    private int texW, texH;

    HudSurface(String name) {
        this.id = Identifier.fromNamespaceAndPath("visudo", "dyn/hud_" + name);
        this.label = "visudo-hud-" + name;
    }

    private static int roundUp(int v) {
        return Math.max(64, (v + 63) / 64 * 64);
    }

    private void ensureTexture(int w, int h) {
        if (texture != null && texW >= w && texH >= h) return;
        TextureManager tm = Minecraft.getInstance().getTextureManager();
        int nw = Math.max(texW, roundUp(w)), nh = Math.max(texH, roundUp(h));
        if (texture != null) tm.release(id);
        texture = new DynamicTexture(() -> label, nw, nh, true);
        tm.register(id, texture);
        texW = nw;
        texH = nh;
    }

    /**
     * Paints a devW x devH picture and draws it with its top-left corner at device pixel (devX, devY). The pose must
     * already be scaled so that one unit is one device pixel. {@code unit} is device pixels per design unit.
     */
    void show(GuiGraphics g, int devX, int devY, int devW, int devH, double unit, Consumer<CanvasGfx> paint) {
        canvas.begin(devW, devH);
        CanvasGfx gfx = new CanvasGfx(canvas, SmoothText.get(), MenuCanvas.get().logoSource, unit);
        paint.accept(gfx);
        gfx.flush();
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
        g.blit(RenderPipelines.GUI_TEXTURED, id, devX + d[0], devY + d[1], 0f, 0f, rw, rh, rw, rh, texW, texH);
    }
}
