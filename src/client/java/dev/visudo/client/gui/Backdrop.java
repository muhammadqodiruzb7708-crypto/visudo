package dev.visudo.client.gui;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** The user's own picture behind the menu, read from visudo/backgrounds. */
final class Backdrop {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("visudo", "menu_background");
    private static String loaded = "";
    private static int width, height;

    private Backdrop() {
    }

    static void draw(GuiGraphics g, Path folder, String name, int screenW, int screenH) {
        if (name.isEmpty()) return;
        if (!name.equals(loaded)) load(folder.resolve(name), name);
        if (width > 0) g.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0, 0, screenW, screenH, screenW, screenH);
    }

    private static void load(Path file, String name) {
        loaded = name;
        width = 0;
        try (InputStream in = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(in);
            width = image.getWidth();
            height = image.getHeight();
            Minecraft.getInstance().getTextureManager().register(ID, new DynamicTexture(() -> "visudo background", image));
        } catch (IOException e) {
            org.slf4j.LoggerFactory.getLogger("visudo").warn("Background picture not read: {} ({}x{})", file, width, height, e);
        }
    }
}
