package dev.visudo.client.gui;

import dev.visudo.core.Modules;
import dev.visudo.menu.CanvasGfx;
import dev.visudo.menu.ClientModel;
import dev.visudo.menu.FrameCache;
import dev.visudo.menu.MenuCore;
import dev.visudo.menu.MenuShell;
import dev.visudo.menu.Motion;
import dev.visudo.menu.Style;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The module menu. Layout and input logic live in {@link MenuShell}; this class only connects it to the game. */
public final class MenuScreen extends Screen {
    private static final MenuCore.State STATE = new MenuCore.State();
    private final Path folder = Minecraft.getInstance().gameDirectory.toPath().resolve("visudo");
    private final Style style = Style.load(folder.resolve("menu.properties"));
    private final ClientModel model = new ClientModel(this::onClose);
    private final MenuShell core = new MenuShell(model, STATE, style);
    private double unit = 1;
    private boolean shift;

    /** Test helper: the next menu opens with this module's settings shown. */
    public static void expandForTest(String moduleId) {
        STATE.expand(moduleId);
    }

    /** Test helper: true when the smooth font is loaded (otherwise the menu falls back to the game font). */
    public static boolean smoothFont() {
        return SmoothText.get() != null;
    }

    private static long composeNs, presentNs, frames;
    private static int[] lastDirty;

    /** Test helper: average time spent composing and uploading the menu picture, in milliseconds, plus its size. */
    public static String frameInfo() {
        if (frames == 0) return "no frames";
        return String.format("frames=%d compose=%.2f ms present=%.2f ms picture=%s", frames, composeNs / 1e6 / frames,
                presentNs / 1e6 / frames, lastDirty == null ? "none" : (lastDirty[2] - lastDirty[0]) + "x" + (lastDirty[3] - lastDirty[1]));
    }

    public MenuScreen() {
        super(Component.literal("visudo"));
    }

    private double guiScale() {
        return Minecraft.getInstance().getWindow().getGuiScale();
    }

    /** Game (GUI) coordinates to menu design units. */
    private double toDesign(double guiCoord) {
        return guiCoord * guiScale() / unit;
    }

    /** Saves what was changed in the menu (sliders and choices are not saved while you drag them). */
    @Override
    public void onClose() {
        Modules.notifyChanged();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        int devW = mc.getWindow().getWidth(), devH = mc.getWindow().getHeight();
        unit = MenuCore.unitFor(devW, devH);
        double gs = guiScale();
        core.mouseMoved(toDesign(mouseX), toDesign(mouseY));
        long t0 = System.nanoTime();
        MenuCanvas canvas = MenuCanvas.get();
        CanvasGfx gfx = new CanvasGfx(canvas.canvas, SmoothText.get(), canvas.logoSource, unit);
        FrameCache frame = new FrameCache(gfx);
        core.draw(frame, devW / unit, devH / unit, System.currentTimeMillis());
        long key = frame.key() * 31 + devW * 65_537L + devH;
        boolean changed = key != canvas.key;
        if (changed) {
            canvas.canvas.begin(devW, devH);
            frame.replay(gfx);
            gfx.flush();
            canvas.key = key;
            canvas.scrimTop = gfx.scrimTop();
            canvas.scrimBottom = gfx.scrimBottom();
        }
        long t1 = System.nanoTime();
        if (changed) canvas.upload();
        Motion motion = core.motion();
        Backdrop.draw(graphics, folder.resolve("backgrounds"), style.background, width, height);
        graphics.pose().pushMatrix();
        graphics.pose().scale((float) (1.0 / gs), (float) (1.0 / gs));
        graphics.fillGradient(0, 0, devW, devH, fade(canvas.scrimTop, motion.alpha()), fade(canvas.scrimBottom, motion.alpha()));
        float s = (float) motion.scale();
        graphics.pose().translate((float) (devW * (motion.dx() + (1 - s) / 2)), (float) (devH * (motion.dy() + (1 - s) / 2)));
        graphics.pose().scale(s, s);
        canvas.present(graphics, motion.alpha());
        graphics.pose().popMatrix();
        composeNs += t1 - t0;
        presentNs += System.nanoTime() - t1;
        frames++;
        lastDirty = canvas.canvas.dirty();
    }

    private static int fade(int argb, double alpha) {
        return ((int) ((argb >>> 24) * alpha) << 24) | (argb & 0xFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        core.mouseDown(toDesign(event.x()), toDesign(event.y()), event.button());
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        core.mouseUp(toDesign(event.x()), toDesign(event.y()), event.button());
        return true;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        core.mouseMoved(toDesign(event.x()), toDesign(event.y()));
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        core.scroll(toDesign(x), toDesign(y), scrollX, scrollY, shift);
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        shift = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
        return super.keyReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        shift = (event.modifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
        if (model.pressKey(event.key())) return true; // a bind is waiting for its key
        core.key(event.key(), (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        core.typed(Character.toString(event.codepoint()));
        return true;
    }
}
