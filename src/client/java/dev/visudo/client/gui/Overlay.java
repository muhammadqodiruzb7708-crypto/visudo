package dev.visudo.client.gui;

import dev.visudo.client.modules.EspModule;
import dev.visudo.client.modules.LightOverlayModule;
import dev.visudo.client.modules.NametagsModule;
import dev.visudo.client.modules.OreFinderModule;
import dev.visudo.client.modules.TracersModule;
import dev.visudo.client.modules.XrayModule;
import dev.visudo.core.Palette;
import dev.visudo.core.Projection;
import dev.visudo.core.SpawnRisk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Esp frames, name tags and tracer lines, drawn straight with the game's own rectangles in one pass. The old way painted
 * a whole-screen picture in software every frame; this one needs a handful of rectangles per creature, so it costs
 * almost nothing. The caller has already scaled the pose so that one unit is one device pixel.
 */
final class Overlay {
    private record Seen(Entity e, int kind, double dist, double x, double y, double z) {
    }

    private Overlay() {
    }

    static void render(GuiGraphics g, Minecraft mc, LocalPlayer p, float partial, int devW, int devH, double unit, double gs,
                       EspModule esp, NametagsModule tags, TracersModule tracers, XrayModule xray) {
        var level = mc.level;
        if (level == null) return;
        Entity cam = mc.getCameraEntity();
        if (cam == null) cam = p;
        Vec3 eye = cam.getEyePosition(partial);
        double yaw = cam.getViewYRot(partial), pitch = cam.getViewXRot(partial);
        double fov = Fov.vertical(mc, p);

        if (xray != null) xray(g, xray, eye, yaw, pitch, fov, devW, devH, unit);
        if (esp == null && tags == null && tracers == null) return;

        double range = Math.max(esp != null ? esp.range() : 0, Math.max(tags != null ? tags.range() : 0, tracers != null ? tracers.range() : 0));
        List<Entity> near = View.near(p, level, range);
        List<Seen> seen = new ArrayList<>(near.size());
        for (Entity e : near) {
            if (e.isRemoved() || e == cam) continue;
            double ex = e.xo + (e.getX() - e.xo) * partial, ey = e.yo + (e.getY() - e.yo) * partial, ez = e.zo + (e.getZ() - e.zo) * partial;
            double dx = ex - eye.x, dy = ey - eye.y, dz = ez - eye.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d > range) continue;
            seen.add(new Seen(e, View.kind(e), d, dx, dy, dz));
        }
        seen.sort(Comparator.comparingDouble(Seen::dist));

        if (tracers != null) tracers(g, tracers, seen, eye, yaw, pitch, fov, devW, devH, unit);
        if (esp != null) esp(g, esp, seen, yaw, pitch, fov, devW, devH, unit);
        if (tags != null) tags(g, mc, tags, seen, yaw, pitch, fov, devW, devH, gs);
    }

    // --- x-ray -------------------------------------------------------------------------------------------------------

    /** Frames around the ores the game has loaded, drawn over everything (so they show through stone). */
    private static void xray(GuiGraphics g, XrayModule xr, Vec3 eye, double yaw, double pitch, double fov, int devW, int devH, double unit) {
        int t = Math.max(1, (int) Math.round(unit));
        int shown = 0, limit = xr.limit();
        double maxD = Math.max(8, xr.radius());
        String style = xr.style();
        boolean wire = XrayModule.WIRE.equals(style), glow = XrayModule.GLOW.equals(style), dot = XrayModule.DOT.equals(style);
        double secs = (System.nanoTime() / 1_000_000L) / 1000.0;
        for (OreFinderModule.Find f : xr.finds()) {
            if (shown >= limit) break;
            double dx = f.x() + 0.5 - eye.x, dy = f.y() - eye.y, dz = f.z() + 0.5 - eye.z;
            double d = Math.sqrt(dx * dx + (dy + 0.5) * (dy + 0.5) + dz * dz);
            if (d > maxD) continue;
            double phase = ((f.x() * 31 + f.y() * 7 + f.z() * 17) & 127) / 128.0;
            double alpha = xr.fade() ? 1.0 - 0.55 * (d / maxD) : 1.0;
            if (xr.pulse()) alpha *= 0.65 + 0.35 * Math.sin(secs * 5.0 + phase * 6.2832);
            int rgb = xr.rgb(f.kind().color, secs, phase);
            int color = Palette.argb(rgb, alpha);
            if (wire) {
                double[] c = Projection.boxCorners(dx, dy, dz, 0.5, 1.0, yaw, pitch, fov, devW, devH);
                if (c == null) continue;
                shown++;
                for (int[] ed : EDGES) {
                    if (c[ed[0] * 3 + 2] <= 0.06 || c[ed[1] * 3 + 2] <= 0.06) continue;
                    double ax = c[ed[0] * 3], ay = c[ed[0] * 3 + 1], bx = c[ed[1] * 3], by = c[ed[1] * 3 + 1];
                    double ddx = bx - ax, ddy = by - ay, len = Math.sqrt(ddx * ddx + ddy * ddy);
                    if (len > 1) segment(g, ax, ay, Math.atan2(ddy, ddx), len, t, color);
                }
                continue;
            }
            Projection.Rect r = Projection.rect(dx, dy, dz, 0.5, 1.0, yaw, pitch, fov, devW, devH);
            if (r == null || r.x1() < 0 || r.x0() > devW || r.y1() < 0 || r.y0() > devH) continue;
            shown++;
            int x0 = (int) Math.round(r.x0()), y0 = (int) Math.round(r.y0()), x1 = (int) Math.round(r.x1()), y1 = (int) Math.round(r.y1());
            if (dot || x1 - x0 < 5) {
                int cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, h = Math.max(2 * t, Math.min(5 * t, (x1 - x0) / 3));
                g.fill(cx - h - 1, cy - h - 1, cx + h + 1, cy + h + 1, Palette.argb(0, 0.55 * alpha));
                g.fill(cx - h, cy - h, cx + h, cy + h, color);
                continue;
            }
            if (glow) {
                frame(g, x0 - 3 * t, y0 - 3 * t, x1 + 3 * t, y1 + 3 * t, 3 * t, 0, Palette.argb(rgb, 0.12 * alpha));
                frame(g, x0 - t, y0 - t, x1 + t, y1 + t, 2 * t, 0, Palette.argb(rgb, 0.30 * alpha));
            } else {
                frame(g, x0 - 1, y0 - 1, x1 + 1, y1 + 1, t + 2, 0, Palette.argb(0, 0.5 * alpha));
            }
            frame(g, x0, y0, x1, y1, t, 0, color);
        }
        xr.shown(shown);
    }

    // --- predicted path ----------------------------------------------------------------------------------------------

    /** The predicted path of the feet as a line, with a mark where the fall ends (red when it will hurt). */
    static void path(GuiGraphics g, Minecraft mc, LocalPlayer p, float partial, int devW, int devH, double unit,
                     double[] xyz, int length, int landingAt, int damage) {
        Entity cam = mc.getCameraEntity() == null ? p : mc.getCameraEntity();
        Vec3 eye = cam.getEyePosition(partial);
        double yaw = cam.getViewYRot(partial), pitch = cam.getViewXRot(partial);
        double fov = Fov.vertical(mc, p);
        int thick = Math.max(2, (int) Math.round(2 * unit));
        Projection.Point last = null;
        for (int i = 0; i < length; i++) {
            Projection.Point at = Projection.project(xyz[i * 3] - eye.x, xyz[i * 3 + 1] + 0.05 - eye.y, xyz[i * 3 + 2] - eye.z,
                yaw, pitch, fov, devW, devH, 0);
            if (last != null && last.onScreen() && at.onScreen()) {
                double dx = at.x() - last.x(), dy = at.y() - last.y(), len = Math.sqrt(dx * dx + dy * dy);
                if (len > 0.5) segment(g, last.x(), last.y(), Math.atan2(dy, dx), len + 1, thick, 0xE04FD1FF);
            }
            if (i == landingAt - 1 && at.onScreen()) {
                int r = (int) Math.round(5 * unit), x = (int) Math.round(at.x()), y = (int) Math.round(at.y());
                g.fill(x - r - 1, y - r - 1, x + r + 1, y + r + 1, 0xAA000000);
                g.fill(x - r, y - r, x + r, y + r, damage > 0 ? 0xFFFF5C5C : 0xFF6BE08A);
            }
            last = at;
        }
    }

    // --- one block ---------------------------------------------------------------------------------------------------

    /** The twelve edges of one block; an edge with an end off the screen is left out. */
    static void block(GuiGraphics g, Minecraft mc, LocalPlayer p, float partial, int devW, int devH, double unit,
                      net.minecraft.core.BlockPos pos, int color) {
        Entity cam = mc.getCameraEntity() == null ? p : mc.getCameraEntity();
        Vec3 eye = cam.getEyePosition(partial);
        double yaw = cam.getViewYRot(partial), pitch = cam.getViewXRot(partial);
        double fov = Fov.vertical(mc, p);
        int thick = Math.max(2, (int) Math.round(2 * unit));
        Projection.Point[] at = new Projection.Point[8];
        for (int i = 0; i < 8; i++) {
            at[i] = Projection.project(pos.getX() + (i & 1) - eye.x, pos.getY() + (i >> 1 & 1) - eye.y, pos.getZ() + (i >> 2 & 1) - eye.z,
                yaw, pitch, fov, devW, devH, 0);
        }
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                int j = i | bit;
                if (j == i || !at[i].onScreen() || !at[j].onScreen()) continue;
                double dx = at[j].x() - at[i].x(), dy = at[j].y() - at[i].y();
                segment(g, at[i].x(), at[i].y(), Math.atan2(dy, dx), Math.sqrt(dx * dx + dy * dy), thick, color);
            }
        }
    }

    // --- light overlay -----------------------------------------------------------------------------------------------

    /** A cross lying on the ground of every marked spot. A spot that is not wholly on the screen is left out. */
    static void lights(GuiGraphics g, Minecraft mc, LocalPlayer p, float partial, int devW, int devH, double unit,
                       List<LightOverlayModule.Spot> spots) {
        Entity cam = mc.getCameraEntity() == null ? p : mc.getCameraEntity();
        Vec3 eye = cam.getEyePosition(partial);
        double yaw = cam.getViewYRot(partial), pitch = cam.getViewXRot(partial);
        double fov = Fov.vertical(mc, p);
        int thick = Math.max(1, (int) Math.round(1.5 * unit));
        double[][] corner = {{0.2, 0.2}, {0.8, 0.8}, {0.8, 0.2}, {0.2, 0.8}};
        Projection.Point[] at = new Projection.Point[4];
        for (LightOverlayModule.Spot s : spots) {
            boolean whole = true;
            for (int i = 0; i < 4 && whole; i++) {
                at[i] = Projection.project(s.pos().getX() + corner[i][0] - eye.x, s.pos().getY() + 0.02 - eye.y,
                    s.pos().getZ() + corner[i][1] - eye.z, yaw, pitch, fov, devW, devH, 0);
                whole = at[i].onScreen();
            }
            if (!whole) continue;
            int color = s.risk() == SpawnRisk.ALWAYS ? 0xF0FF4D4D : 0xF0FFD23F;
            for (int i = 0; i < 4; i += 2) {
                double dx = at[i + 1].x() - at[i].x(), dy = at[i + 1].y() - at[i].y();
                segment(g, at[i].x(), at[i].y(), Math.atan2(dy, dx), Math.sqrt(dx * dx + dy * dy), thick, color);
            }
        }
    }

    // --- esp ---------------------------------------------------------------------------------------------------------

    private static final int[][] EDGES = {{0, 1}, {1, 5}, {5, 4}, {4, 0}, {2, 3}, {3, 7}, {7, 6}, {6, 2}, {0, 2}, {1, 3}, {4, 6}, {5, 7}};

    private static void esp(GuiGraphics g, EspModule esp, List<Seen> seen, double yaw, double pitch, double fov, int devW, int devH, double unit) {
        int shown = 0, limit = esp.count();
        int t = Math.max(1, (int) Math.round(unit));
        String style = esp.style(), anim = esp.animation();
        boolean pulse = EspModule.ANIM_PULSE.equals(anim), scan = EspModule.ANIM_SCAN.equals(anim), wave = EspModule.ANIM_WAVE.equals(anim);
        double secs = (System.nanoTime() / 1_000_000L) / 1000.0;
        boolean wire = EspModule.WIRE.equals(style), glow = EspModule.GLOW.equals(style), fill = EspModule.FILL.equals(style);
        boolean corners = EspModule.CORNERS.equals(style);
        for (Seen s : seen) {
            if (shown >= limit) break;
            if (s.dist() > esp.range() || !esp.wants(s.kind())) continue;
            Entity e = s.e();
            Projection.Rect r = Projection.rect(s.x(), s.y(), s.z(), e.getBbWidth() / 2, e.getBbHeight(), yaw, pitch, fov, devW, devH);
            if (r == null || r.x1() < 0 || r.x0() > devW || r.y1() < 0 || r.y0() > devH) continue;
            shown++;
            double phase = (e.getId() * 0.137) % 1.0;
            double hp = e instanceof LivingEntity hl && hl.getMaxHealth() > 0 ? Math.max(0, Math.min(1, hl.getHealth() / hl.getMaxHealth())) : 1.0;
            int rgb = esp.rgb(s.kind(), hp, secs, phase);
            double alpha = pulse ? 0.62 + 0.38 * Math.sin(secs * 5.0 + phase * 6.2832) : 1.0;
            int color = Palette.argb(rgb, alpha);
            int x0 = (int) Math.round(r.x0()), y0 = (int) Math.round(r.y0()), x1 = (int) Math.round(r.x1()), y1 = (int) Math.round(r.y1());
            if (x1 - x0 < 6) { // far away: a small square is all that fits
                int cx = (x0 + x1) / 2, cy = (y0 + y1) / 2, h = 3 * t;
                g.fill(cx - h - 1, cy - h - 1, cx + h + 1, cy + h + 1, 0xAA000000);
                g.fill(cx - h, cy - h, cx + h, cy + h, color);
                continue;
            }
            if (wire) {
                double[] c = Projection.boxCorners(s.x(), s.y(), s.z(), e.getBbWidth() / 2, e.getBbHeight(), yaw, pitch, fov, devW, devH);
                if (c != null) {
                    for (int[] ed : EDGES) {
                        double ax = c[ed[0] * 3], ay = c[ed[0] * 3 + 1], bx = c[ed[1] * 3], by = c[ed[1] * 3 + 1];
                        if (c[ed[0] * 3 + 2] <= 0.06 || c[ed[1] * 3 + 2] <= 0.06) continue;
                        double dx = bx - ax, dy = by - ay, len = Math.sqrt(dx * dx + dy * dy);
                        if (len > 1) segment(g, ax, ay, Math.atan2(dy, dx), len, t + 1, color);
                    }
                }
            } else {
                if (fill) g.fill(x0, y0, x1, y1, Palette.argb(rgb, 0.16 * alpha));
                int len = corners ? Math.max(4, Math.min(x1 - x0, y1 - y0) * 28 / 100) : 0;
                if (corners && wave) len = Math.max(3, (int) Math.round(len * (0.7 + 0.3 * Math.sin(secs * 4.0 + phase * 6.2832))));
                if (glow) {
                    frame(g, x0 - 3 * t, y0 - 3 * t, x1 + 3 * t, y1 + 3 * t, 3 * t, 0, Palette.argb(rgb, 0.12 * alpha));
                    frame(g, x0 - t, y0 - t, x1 + t, y1 + t, 2 * t, 0, Palette.argb(rgb, 0.30 * alpha));
                } else {
                    frame(g, x0 - 1, y0 - 1, x1 + 1, y1 + 1, t + 2, len, 0xAA000000);
                }
                frame(g, x0, y0, x1, y1, t, len, color);
            }
            if (scan && y1 - y0 > 8) {
                double f = (secs * 0.9 + phase) % 1.0;
                int sy = y0 + (int) Math.round((y1 - y0) * f);
                g.fill(x0, Math.max(y0, sy - 4 * t), x1, sy, Palette.argb(rgb, 0.12));
                g.fill(x0, sy, x1, Math.min(y1, sy + 2 * t), Palette.argb(rgb, 0.9));
            }
            if (esp.health() && e instanceof LivingEntity le && le.getMaxHealth() > 0) {
                float f = Math.max(0f, Math.min(1f, le.getHealth() / le.getMaxHealth()));
                int bx1 = x0 - 2 * t - 1, bx0 = bx1 - t - 1, full = y1 - y0;
                g.fill(bx0 - 1, y0 - 1, bx1 + 1, y1 + 1, 0xAA000000);
                int fillH = Math.max(1, Math.round(full * f));
                int green = (int) (255 * (1 - f)), red = (int) (255 * Math.min(1f, f * 1.4f));
                g.fill(bx0, y1 - fillH, bx1, y1, 0xFF000000 | (green << 16) | (red << 8) | 0x30);
            }
        }
        esp.shown(shown);
    }

    /** An outline of thickness t; with len > 0 only the corners (len long) are drawn. */
    private static void frame(GuiGraphics g, int x0, int y0, int x1, int y1, int t, int len, int color) {
        if (len <= 0) {
            g.fill(x0, y0, x1, y0 + t, color);
            g.fill(x0, y1 - t, x1, y1, color);
            g.fill(x0, y0 + t, x0 + t, y1 - t, color);
            g.fill(x1 - t, y0 + t, x1, y1 - t, color);
            return;
        }
        g.fill(x0, y0, x0 + len, y0 + t, color);
        g.fill(x0, y0, x0 + t, y0 + len, color);
        g.fill(x1 - len, y0, x1, y0 + t, color);
        g.fill(x1 - t, y0, x1, y0 + len, color);
        g.fill(x0, y1 - t, x0 + len, y1, color);
        g.fill(x0, y1 - len, x0 + t, y1, color);
        g.fill(x1 - len, y1 - t, x1, y1, color);
        g.fill(x1 - t, y1 - len, x1, y1, color);
    }

    // --- name tags ---------------------------------------------------------------------------------------------------

    private static void tags(GuiGraphics g, Minecraft mc, NametagsModule tags, List<Seen> seen, double yaw, double pitch, double fov, int devW, int devH, double gs) {
        int shown = 0, limit = tags.count();
        float ts = (float) Math.max(1.0, Math.round(gs * 0.8));
        var font = mc.font;
        for (Seen s : seen) {
            if (shown >= limit) break;
            if (s.dist() > tags.range() || !tags.wants(s.kind())) continue;
            Entity e = s.e();
            Projection.Rect r = Projection.rect(s.x(), s.y(), s.z(), e.getBbWidth() / 2, e.getBbHeight(), yaw, pitch, fov, devW, devH);
            if (r == null) continue;
            double cx = (r.x0() + r.x1()) / 2;
            if (cx < 0 || cx > devW || r.y0() < 0 || r.y0() > devH) continue;
            shown++;
            StringBuilder sb = new StringBuilder(e.getName().getString());
            if (tags.health() && e instanceof LivingEntity le) sb.append("  ").append(Math.round(le.getHealth())).append('/').append(Math.round(le.getMaxHealth()));
            if (tags.distance()) sb.append("  ").append(Math.round(s.dist())).append('m');
            String text = sb.toString();
            int w = font.width(text);
            float px = (float) cx, py = (float) r.y0() - 4 * ts - 9 * ts;
            g.pose().pushMatrix();
            g.pose().translate(px, py);
            g.pose().scale(ts, ts);
            g.fill(-w / 2 - 2, -1, w / 2 + 2, 9, 0x99000000);
            g.fill(-w / 2 - 2, 9, w / 2 + 2, 10, View.color(s.kind()) & 0x00FFFFFF | 0xCC000000);
            g.drawString(font, text, -w / 2, 0, 0xFFFFFFFF, false);
            g.pose().popMatrix();
        }
        tags.shown(shown);
    }

    // --- tracers -----------------------------------------------------------------------------------------------------

    private static void tracers(GuiGraphics g, TracersModule tr, List<Seen> seen, Vec3 eye, double yaw, double pitch, double fov, int devW, int devH, double unit) {
        boolean bottom = tr.fromBottom();
        double margin = Math.max(14, devH / 40.0);
        double ax = devW / 2.0, ay = bottom ? devH - Math.max(6, devH / 90.0) : devH / 2.0;
        int thick = Math.max(1, (int) Math.round(tr.width() * unit));
        int shown = 0, limit = tr.count();
        for (Seen s : seen) {
            if (shown >= limit) break;
            if (s.dist() > tr.range() || !tr.wants(s.kind())) continue;
            Entity e = s.e();
            Projection.Point pt = Projection.project(s.x(), s.y() + e.getBbHeight() / 2, s.z(), yaw, pitch, fov, devW, devH, margin);
            shown++;
            int strong = View.color(s.kind());
            int line = (strong & 0x00FFFFFF) | (pt.onScreen() ? 0xEE000000 : 0xAA000000);
            double sx = ax, sy = ay, dx = pt.x() - ax, dy = pt.y() - ay, len = Math.sqrt(dx * dx + dy * dy);
            if (!bottom && len > 1e-6) { // keep the middle of the screen clear around the crosshair
                double gap = Math.min(len, 14 * unit);
                sx += dx / len * gap;
                sy += dy / len * gap;
                len -= gap;
            }
            if (len > 1) {
                segment(g, sx, sy, Math.atan2(dy, dx), len, thick + 2, 0x66000000);
                segment(g, sx, sy, Math.atan2(dy, dx), len, thick, line);
            }
            int rad = (int) Math.round((pt.onScreen() ? 4.5 : 3.5) * unit);
            int px = (int) Math.round(pt.x()), py = (int) Math.round(pt.y());
            g.fill(px - rad - 1, py - rad - 1, px + rad + 1, py + rad + 1, 0x88000000);
            g.fill(px - rad, py - rad, px + rad, py + rad, strong);
        }
        tr.shown(shown);
    }

    /** One straight line as a single rotated rectangle, starting at (x, y). */
    private static void segment(GuiGraphics g, double x, double y, double angle, double len, int thick, int color) {
        g.pose().pushMatrix();
        g.pose().translate((float) x, (float) y);
        g.pose().rotate((float) angle);
        g.fill(0, -thick / 2, (int) Math.round(len), thick - thick / 2, color);
        g.pose().popMatrix();
    }
}
