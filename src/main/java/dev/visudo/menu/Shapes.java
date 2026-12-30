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

    private static int lerp(int a, int b, double t) {
        int out = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int x = (a >>> sh) & 255, y = (b >>> sh) & 255;
            out |= ((int) Math.round(x + (y - x) * t) & 255) << sh;
        }
        return out;
    }

    /** A rounded rectangle filled with a vertical gradient (top colour to bottom colour). */
    public static void gradient(Sink s, double x, double y, double w, double h, double radius, int top, int bottom) {
        gradient(s, x, y, w, h, radius, t -> lerp(top, bottom, t));
    }

    /** Rangi balandlik bo'yicha funksiya bilan berilgan yumaloq to'rtburchak ({@code t} - tepadan 0..1). */
    public static void gradient(Sink s, double x, double y, double w, double h, double radius, java.util.function.DoubleToIntFunction at) {
        int x0 = (int) Math.round(x), y0 = (int) Math.round(y);
        int x1 = (int) Math.round(x + w), y1 = (int) Math.round(y + h);
        int hh = y1 - y0;
        if (x1 <= x0 || hh <= 0) return;
        int r = (int) Math.min(Math.round(radius), Math.min((x1 - x0) / 2, hh / 2));
        int[][] m = r > 0 ? mask(r, 0) : null;
        int runStart = -1, runColor = 0;
        for (int j = 0; j <= hh; j++) {
            boolean inMiddle = j < hh && j >= r && j < hh - r;
            int color = j < hh ? at.applyAsInt((j + 0.5) / hh) : 0;
            if (runStart >= 0 && (!inMiddle || color != runColor)) {
                quad(s, x0, y0 + runStart, x1 - x0, j - runStart, runColor);
                runStart = -1;
            }
            if (j >= hh) break;
            if (inMiddle) {
                if (runStart < 0) {
                    runStart = j;
                    runColor = color;
                }
                continue;
            }
            if (r == 0) {
                quad(s, x0, y0 + j, x1 - x0, 1, color);
                continue;
            }
            int row = j < r ? j : hh - 1 - j;
            quad(s, x0 + r, y0 + j, x1 - x0 - 2 * r, 1, color);
            int col = 0;
            while (col < r) {
                int cov = m[row][col];
                int end = col + 1;
                while (end < r && m[row][end] == cov) end++;
                if (cov > 0) {
                    int c = scale(color, cov);
                    quad(s, x0 + col, y0 + j, end - col, 1, c);
                    quad(s, x1 - end, y0 + j, end - col, 1, c);
                }
                col = end;
            }
        }
    }
}
