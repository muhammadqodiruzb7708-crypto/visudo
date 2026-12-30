package dev.visudo.client.gui;

import dev.visudo.client.modules.BlockMarkModule;
import dev.visudo.core.BlockMarks;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Projection;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Draws the name and distance of each block mark where the block is on the screen. */
public final class BlockMarkHud {
    private static final double RANGE = 512;

    private BlockMarkHud() {
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visudo", "block-marks"), BlockMarkHud::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        Module module = Modules.get("block-mark");
        if (p == null || mc.level == null || mc.options.hideGui || module == null || !module.isEnabled()) return;
        if (!mc.options.getCameraType().isFirstPerson()) return;
        Entity cam = mc.getCameraEntity() == null ? p : mc.getCameraEntity();
        float partial = delta.getGameTimeDeltaPartialTick(false);
        Vec3 eye = cam.getEyePosition(partial);
        double yaw = cam.getViewYRot(partial), pitch = cam.getViewXRot(partial), fov = Fov.vertical(mc, p);
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        String world = BlockMarkModule.world(), dim = BlockMarkModule.dimension();
        for (BlockMarks.Mark m : BlockMarkModule.marks().all()) {
            if (!m.world.equals(world) || !m.dim.equals(dim)) continue;
            double dx = m.x + 0.5 - eye.x, dy = m.y + 1.3 - eye.y, dz = m.z + 0.5 - eye.z;
            double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (distance > RANGE) continue;
            Projection.Point at = Projection.project(dx, dy, dz, yaw, pitch, fov, w, h, 0);
            if (!at.onScreen()) continue;
            String text = m.name + " " + Math.round(distance) + "m";
            int half = mc.font.width(text) / 2, x = (int) at.x(), y = (int) at.y();
            g.fill(x - half - 2, y - 11, x + half + 2, y, 0x99000000);
            g.fill(x - half - 2, y, x + half + 2, y + 1, 0xFF000000 | m.color);
            g.drawString(mc.font, text, x - half, y - 9, 0xFF000000 | m.color, false);
        }
    }
}
