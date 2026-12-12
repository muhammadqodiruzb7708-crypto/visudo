package dev.visudo.client.gui;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.TreeSet;

/** Test-only helper: prints the shape of a few game classes so the menu code can use them correctly. */
public final class ApiProbe {
    private ApiProbe() {
    }

    public static void run() {
        String[] names = {
            "net.minecraft.client.renderer.texture.DynamicTexture",
            "net.minecraft.client.renderer.texture.AbstractTexture",
            "net.minecraft.client.renderer.texture.TextureManager",
            "com.mojang.blaze3d.platform.NativeImage",
            "net.minecraft.client.gui.GuiGraphics",
            "com.mojang.blaze3d.textures.GpuTexture",
            "com.mojang.blaze3d.textures.GpuTextureView",
            "com.mojang.blaze3d.textures.FilterMode",
            "org.lwjgl.stb.STBTruetype",
            "org.lwjgl.stb.STBTTFontinfo",
        };
        for (String n : names) {
            try {
                Class<?> c = Class.forName(n);
                System.out.println("VISUDO-PROBE class " + n + " extends " + c.getSuperclass());
                for (Constructor<?> k : c.getDeclaredConstructors()) {
                    if (Modifier.isPublic(k.getModifiers())) System.out.println("VISUDO-PROBE   new " + Arrays.toString(k.getParameterTypes()));
                }
                TreeSet<String> ms = new TreeSet<>();
                for (Method m : c.getMethods()) {
                    String s = m.getName();
                    if (n.endsWith("STBTruetype") && !(s.contains("InitFont") || s.contains("ScaleFor") || s.contains("MakeCodepointBitmapSubpixel")
                        || s.contains("GetCodepointBitmapBoxSubpixel") || s.contains("GetCodepointHMetrics") || s.contains("KernAdvance")
                        || s.contains("GetFontVMetrics"))) continue;
                    if (n.endsWith("GuiGraphics") && !(s.equals("blit") || s.equals("fill") || s.startsWith("enableScissor") || s.startsWith("drawString")
                        || s.equals("fillGradient") || s.equals("blitSprite"))) continue;
                    ms.add((Modifier.isStatic(m.getModifiers()) ? "static " : "") + m.getReturnType().getSimpleName() + " " + s
                        + Arrays.toString(m.getParameterTypes()).replace("class ", "").replace("interface ", ""));
                }
                for (String s : ms) System.out.println("VISUDO-PROBE   " + s);
            } catch (Throwable t) {
                System.out.println("VISUDO-PROBE MISSING " + n + " " + t);
            }
        }
    }
}
