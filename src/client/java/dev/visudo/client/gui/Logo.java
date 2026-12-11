package dev.visudo.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * The visudo logo (a round crop) as pre-scaled textures. The smallest texture that is at least as big as the target
 * size on screen is used, so the game only ever shrinks it a little, which keeps it sharp.
 */
public final class Logo {
    private static final int[] SIZES = {32, 48, 64, 96, 128};
    private static final Identifier[] IDS = new Identifier[SIZES.length];
    private static final Boolean[] FOUND = new Boolean[SIZES.length];

    private Logo() {
    }

    private static int index(int devicePx) {
        for (int i = 0; i < SIZES.length; i++) {
            if (SIZES[i] >= devicePx) return i;
        }
        return SIZES.length - 1;
    }

    private static boolean found(int i) {
        if (FOUND[i] == null) {
            IDS[i] = Identifier.fromNamespaceAndPath("visudo", "textures/gui/logo_" + SIZES[i] + ".png");
            FOUND[i] = Minecraft.getInstance().getResourceManager().getResource(IDS[i]).isPresent();
        }
        return FOUND[i];
    }

    /** True when the texture for this size is in the jar. */
    public static boolean available(int devicePx) {
        return found(index(devicePx));
    }

    /**
     * Draws the logo into a square of {@code size} units at (x, y) in the current coordinates.
     * {@code devicePx} is how many real screen pixels that square covers. Returns false if the texture is missing.
     */
    public static boolean draw(GuiGraphics g, int x, int y, int size, int devicePx) {
        int i = index(devicePx);
        if (!found(i)) return false;
        int t = SIZES[i];
        g.blit(RenderPipelines.GUI_TEXTURED, IDS[i], x, y, 0f, 0f, size, size, t, t, t, t);
        return true;
    }
}
