package dev.visudo.client.gui;

import dev.visudo.client.modules.BoxModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Dunyodagi kublarning qirralarini ekranga chizadi (tanlangan bino, qo'yiladigan chizma). */
final class WorldBoxes {
    private static final double NEAR = 0.05;

    private WorldBoxes() {
    }

    static List<BoxModule.Frame> frames() {
        List<BoxModule.Frame> out = new ArrayList<>();
        for (Module m : Modules.all()) if (m.isEnabled() && m instanceof BoxModule b) out.addAll(b.frames());
        return out;
    }

    static void render(GuiGraphics g, Minecraft mc, LocalPlayer p, List<BoxModule.Frame> frames, float partial, int w, int h, double unit) {
        Entity cam = mc.getCameraEntity() == null ? p : mc.getCameraEntity();
        Vec3 eye = cam.getEyePosition(partial);
        double ya = Math.toRadians(cam.getViewYRot(partial)), pi = Math.toRadians(cam.getViewXRot(partial));
        double[] f = {-Math.sin(ya) * Math.cos(pi), -Math.sin(pi), Math.cos(ya) * Math.cos(pi)};
        double[] r = {-Math.cos(ya), 0, -Math.sin(ya)};
        double[] u = {-r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1]};
        double tan = Math.tan(Math.toRadians(Math.max(1, Math.min(170, Fov.vertical(mc, p)))) / 2);
        for (BoxModule.Frame b : frames) {
            BlockPos lo = BlockPos.min(b.a(), b.b()), hi = BlockPos.max(b.a(), b.b()).offset(1, 1, 1);
            double[][] c = new double[8][];
            for (int i = 0; i < 8; i++) {
                double dx = ((i & 1) == 0 ? lo.getX() : hi.getX()) - eye.x, dy = ((i & 2) == 0 ? lo.getY() : hi.getY()) - eye.y,
                    dz = ((i & 4) == 0 ? lo.getZ() : hi.getZ()) - eye.z;
                c[i] = new double[] {dx * r[0] + dz * r[2], dx * u[0] + dy * u[1] + dz * u[2], dx * f[0] + dy * f[1] + dz * f[2]};
            }
            int thick = Math.max(2, (int) Math.round(2.2 * unit));
            for (int i = 0; i < 8; i++) {
                for (int bit = 1; bit <= 4; bit <<= 1) {
                    if ((i & bit) != 0) continue;
                    int j = i | bit;
                    boolean front = b.front() >= 0 && onSide(i, b.front()) && onSide(j, b.front());
                    line(g, c[i], c[j], tan, w, h, front ? thick * 2 : thick, front ? 0xFFFFD34D : b.color());
                }
            }
        }
    }

    /** Burchak shu yonda yotadimi: 0 janub (+z), 1 g'arb (-x), 2 shimol (-z), 3 sharq (+x). */
    private static boolean onSide(int corner, int side) {
        return switch (side) {
            case 0 -> (corner & 4) != 0;
            case 1 -> (corner & 1) == 0;
            case 2 -> (corner & 4) == 0;
            default -> (corner & 1) != 0;
        };
    }

    private static void line(GuiGraphics g, double[] a, double[] b, double tan, int w, int h, int thick, int color) {
        if (a[2] < NEAR && b[2] < NEAR) return;
        if (a[2] < NEAR) a = cut(a, b);
        else if (b[2] < NEAR) b = cut(b, a);
        double k = h / (2 * tan);
        double x0 = w / 2.0 + a[0] / a[2] * k, y0 = h / 2.0 - a[1] / a[2] * k, x1 = w / 2.0 + b[0] / b[2] * k, y1 = h / 2.0 - b[1] / b[2] * k;
        // ekrandan juda uzoqqa ketgan qism qirqiladi (Liang-Barsky)
        double dx = x1 - x0, dy = y1 - y0, t0 = 0, t1 = 1, m = 40;
        double[][] edges = {{-dx, x0 + m}, {dx, w + m - x0}, {-dy, y0 + m}, {dy, h + m - y0}};
        for (double[] e : edges) {
            if (e[0] == 0) {
                if (e[1] < 0) return;
                continue;
            }
            double t = e[1] / e[0];
            if (e[0] < 0) t0 = Math.max(t0, t);
            else t1 = Math.min(t1, t);
        }
        if (t0 >= t1) return;
        Overlay.segment(g, x0 + dx * t0, y0 + dy * t0, Math.atan2(dy, dx), Math.hypot(dx, dy) * (t1 - t0), thick, color);
    }

    private static double[] cut(double[] behind, double[] ahead) {
        double t = (NEAR - behind[2]) / (ahead[2] - behind[2]);
        return new double[] {behind[0] + (ahead[0] - behind[0]) * t, behind[1] + (ahead[1] - behind[1]) * t, NEAR};
    }
}
