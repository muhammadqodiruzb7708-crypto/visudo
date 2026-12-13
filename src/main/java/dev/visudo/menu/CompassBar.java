package dev.visudo.menu;

import dev.visudo.core.Bearing;
import java.util.ArrayList;
import java.util.List;

/** A horizontal compass strip: shows where the player looks and puts markers where places lie. Minecraft-free. */
public final class CompassBar {
    /** A place on the strip. {@code rel} is degrees to the right (+) or left (-) of the view direction. */
    public record Marker(double rel, String label, int color) {
    }

    private static final int PANEL_TOP = 0xE61D1C33, PANEL_BOT = 0xE612111F, RIM = 0x2CFFFFFF;
    private static final int TICK = 0x55FFFFFF, TICK_BIG = 0xAAFFFFFF, WHITE = 0xFFFFFFFF, ACCENT = 0xFF9C92FF, MUTED = 0xFF9A9AB2;
    public static final double HEIGHT = 54, RANGE = 90;
    private static final double PAD = 14;

    private CompassBar() {
    }

    /** Draws the strip with its top-left corner at (x, y) and the given width (design units). */
    public static void draw(Gfx g, double x, double y, double w, double yaw, List<Marker> markers) {
        g.shadow(x, y, w, HEIGHT, 14, 8, 0x58000000);
        g.gradient(x, y, w, HEIGHT, 14, PANEL_TOP, PANEL_BOT);
        g.stroke(x, y, w, HEIGHT, 14, 1, RIM);
        double cx = x + w / 2, half = w / 2 - PAD;
        g.clip(x + 2, y + 1, w - 4, HEIGHT - 2);
        for (int deg = 0; deg < 360; deg += 15) {
            double rel = Bearing.relative(deg, yaw);
            if (Math.abs(rel) > RANGE) continue;
            double px = cx + rel / RANGE * half;
            boolean big = deg % 90 == 0;
            g.rect(px - 0.5, y + (big ? 8 : 9), 1, big ? 8 : 4, big ? TICK_BIG : TICK);
            if (big) {
                String c = Bearing.cardinal(deg);
                g.text(c, px - g.width(c, 13, true) / 2, y + 23, 13, deg == 180 ? 0xFFFF8A8A : WHITE, true);
            }
        }
        List<double[]> used = new ArrayList<>();
        for (Marker m : markers) {
            double rel = m.rel();
            boolean edge = Math.abs(rel) > RANGE;
            double px = cx + Math.max(-RANGE, Math.min(RANGE, rel)) / RANGE * half;
            int col = edge ? (m.color() & 0x00FFFFFF) | 0x66000000 : m.color();
            g.round(px - 4.5, y + 36 - 4.5, 9, 9, 4.5, 0xFF12111F);
            g.round(px - 3.5, y + 36 - 3.5, 7, 7, 3.5, col);
            if (edge) continue;
            double tw = g.width(m.label(), 11, false);
            double lx = px - tw / 2;
            boolean clash = false;
            for (double[] u : used) if (lx < u[1] + 6 && lx + tw > u[0] - 6) clash = true;
            if (!clash) {
                used.add(new double[] {lx, lx + tw});
                g.text(m.label(), lx, y + 47, 11, 0xFFE4E4F0, false);
            }
        }
        g.unclip();
        g.rect(cx - 1, y + 3, 2, 7, ACCENT);
    }
}
