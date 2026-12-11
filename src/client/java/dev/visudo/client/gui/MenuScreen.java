package dev.visudo.client.gui;

import dev.visudo.menu.ClientModel;
import dev.visudo.menu.MenuCore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** The module menu. All layout and input logic lives in {@link MenuCore}; this class only connects it to the game. */
public final class MenuScreen extends Screen {
    private static final MenuCore.State STATE = new MenuCore.State();
    private static final double DESIGN_W = 1258, DESIGN_H = 705;

    private final MenuCore core = new MenuCore(new ClientModel(this::onClose), STATE);
    private double unit = 1;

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

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        Minecraft mc = Minecraft.getInstance();
        int devW = mc.getWindow().getWidth(), devH = mc.getWindow().getHeight();
        unit = Math.max(0.5, Math.min(2.0, Math.min(devW / DESIGN_W, devH / DESIGN_H)));
        double gs = guiScale();
        core.mouseMoved(toDesign(mouseX), toDesign(mouseY));
        graphics.pose().pushMatrix();
        graphics.pose().scale((float) (1.0 / gs), (float) (1.0 / gs));
        McGfx gfx = new McGfx(graphics, mc.font, unit);
        core.draw(gfx, devW / unit, devH / unit, System.currentTimeMillis());
        gfx.flush();
        graphics.pose().popMatrix();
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
        core.scroll(toDesign(x), toDesign(y), scrollY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        core.key(event.key(), (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        core.typed(Character.toString(event.codepoint()));
        return true;
    }
}
