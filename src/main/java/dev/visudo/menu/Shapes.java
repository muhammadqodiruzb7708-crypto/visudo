package dev.visudo.menu;

import java.util.HashMap;
import java.util.Map;

/** Anti-aliased rounded rectangles built from device-pixel quads. */
public final class Shapes {
    public interface Sink {
        void quad(int x, int y, int w, int h, int argb);
    }

    private static final Map<Long, int[][]> MASKS = new HashMap<>();

    private Shapes() {
    }

    /** Coverage (0..255) of the top-left corner square of radius r, ring thickness t (t = 0 means filled). */
    private static int[][] mask(int r, int t) {
        long key = ((long) r << 32) | t;
        int[][] m = MASKS.get(key);
        if (m != null) return m;
        m = new int[r][r];
        double inner = t > 0 ? Math.max(0, r - t) : 0;
        for (int row = 0; row < r; row++) {
            for (int col = 0; col < r; col++) {
                int hit = 0;
                for (int sy = 0; sy < 4; sy++) {
                    for (int sx = 0; sx < 4; sx++) {
                        double dx = r - (col + (sx + 0.5) / 4.0);
                        double dy = r - (row + (sy + 0.5) / 4.0);
                        double d = dx * dx + dy * dy;
                        if (d <= (double) r * r && (t == 0 || d > inner * inner)) hit++;
                    }
                }
                m[row][col] = hit * 255 / 16;
            }
        }
        MASKS.put(key, m);
        return m;
    }

    private static int scale(int argb, int coverage) {
        int a = ((argb >>> 24) * coverage + 127) / 255;
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    private static void quad(Sink s, int x, int y, int w, int h, int argb) {
        if (w > 0 && h > 0 && (argb >>> 24) != 0) s.quad(x, y, w, h, argb);
    }

    private static void corners(Sink s, int x0, int y0, int x1, int y1, int[][] m, int argb) {
        int r = m.length;
        for (int row = 0; row < r; row++) {
            int col = 0;
            while (col < r) {
                int cov = m[row][col];
                int end = col + 1;
                while (end < r && m[row][end] == cov) end++;
                if (cov > 0) {
                    int c = scale(argb, cov);
                    int n = end - col;
                    quad(s, x0 + col, y0 + row, n, 1, c);
                    quad(s, x1 - end, y0 + row, n, 1, c);
                    quad(s, x0 + col, y1 - 1 - row, n, 1, c);
                    quad(s, x1 - end, y1 - 1 - row, n, 1, c);
                }
                col = end;
            }
        }
    }

    public static void fill(Sink s, double x, double y, double w, double h, double radius, int argb) {
        int x0 = (int) Math.round(x), y0 = (int) Math.round(y);
        int x1 = (int) Math.round(x + w), y1 = (int) Math.round(y + h);
        if (x1 <= x0 || y1 <= y0) return;
        int r = (int) Math.min(Math.round(radius), Math.min((x1 - x0) / 2, (y1 - y0) / 2));
        if (r <= 0) {
            quad(s, x0, y0, x1 - x0, y1 - y0, argb);
            return;
        }
        quad(s, x0, y0 + r, x1 - x0, y1 - y0 - 2 * r, argb);
        quad(s, x0 + r, y0, x1 - x0 - 2 * r, r, argb);
        quad(s, x0 + r, y1 - r, x1 - x0 - 2 * r, r, argb);
        corners(s, x0, y0, x1, y1, mask(r, 0), argb);
    }

    public static void ring(Sink s, double x, double y, double w, double h, double radius, double thickness, int argb) {
        int x0 = (int) Math.round(x), y0 = (int) Math.round(y);
        int x1 = (int) Math.round(x + w), y1 = (int) Math.round(y + h);
        if (x1 <= x0 || y1 <= y0) return;
        int t = Math.max(1, (int) Math.round(thickness));
        int r = (int) Math.min(Math.round(radius), Math.min((x1 - x0) / 2, (y1 - y0) / 2));
        r = Math.max(r, t);
        quad(s, x0 + r, y0, x1 - x0 - 2 * r, t, argb);
        quad(s, x0 + r, y1 - t, x1 - x0 - 2 * r, t, argb);
        quad(s, x0, y0 + r, t, y1 - y0 - 2 * r, argb);
        quad(s, x1 - t, y0 + r, t, y1 - y0 - 2 * r, argb);
        corners(s, x0, y0, x1, y1, mask(r, t), argb);
    }
}
