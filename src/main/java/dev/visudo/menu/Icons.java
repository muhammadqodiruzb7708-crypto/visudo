package dev.visudo.menu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Vector line icons on a 24 grid. Each icon is turned into an anti-aliased coverage mask for the exact size in
 * device pixels (distance-field based), cached, and drawn as quads. No texture files are needed, and the icons are
 * sharp at any menu scale.
 */
public final class Icons {
    public static final int COMBAT = 0, PLAYER = 1, MOVEMENT = 2, RENDER = 3, WORLD = 4, MISC = 5, SLIDERS = 6, STAR = 7,
        AUTOPILOT = 8, SEARCH = 9, DOWN = 10, RIGHT = 11, CLOSE = 12, CHECK = 13, PLUS = 14, MINUS = 15, LEFT = 16,
        PALETTE = 17, SAVE = 18, UNDO = 19, PLACE = 20;
    public static final int COUNT = 21;

    private static final double SW = 1.9;

    private Icons() {
    }

    private static final class Path {
        final List<double[]> pts = new ArrayList<>();
        boolean closed, fill;
        double sw = SW;

        Path m(double x, double y) {
            pts.add(new double[] {x, y});
            return this;
        }

        Path l(double x, double y) {
            return m(x, y);
        }

        Path c(double x1, double y1, double x2, double y2, double x3, double y3) {
            double[] p0 = pts.get(pts.size() - 1);
            for (int i = 1; i <= 14; i++) {
                double t = i / 14.0, u = 1 - t;
                pts.add(new double[] {
                    u * u * u * p0[0] + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3,
                    u * u * u * p0[1] + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3});
            }
            return this;
        }

        Path close() {
            closed = true;
            return this;
        }

        Path filled(double grow) {
            fill = true;
            closed = true;
            sw = grow * 2;
            return this;
        }
    }

    private static final class Def {
        final List<Path> paths = new ArrayList<>();
        final List<double[]> cuts = new ArrayList<>(); // circles removed from strokes
    }

    private static Path line(double x0, double y0, double x1, double y1) {
        return new Path().m(x0, y0).l(x1, y1);
    }

    private static Path ellipse(double cx, double cy, double rx, double ry) {
        Path p = new Path();
        for (int i = 0; i < 56; i++) {
            double a = i * Math.PI * 2 / 56;
            p.m(cx + rx * Math.cos(a), cy + ry * Math.sin(a));
        }
        return p.close();
    }

    private static Path rrect(double x, double y, double w, double h, double r) {
        Path p = new Path();
        double[][] cs = {{x + w - r, y + r, -90}, {x + w - r, y + h - r, 0}, {x + r, y + h - r, 90}, {x + r, y + r, 180}};
        for (double[] c : cs) {
            for (int i = 0; i <= 8; i++) {
                double a = Math.toRadians(c[2] + 90.0 * i / 8);
                p.m(c[0] + r * Math.cos(a), c[1] + r * Math.sin(a));
            }
        }
        return p.close();
    }

    private static Path poly(boolean close, double... c) {
        Path p = new Path().m(c[0], c[1]);
        for (int i = 2; i < c.length; i += 2) p.l(c[i], c[i + 1]);
        return close ? p.close() : p;
    }

    private static final Def[] DEFS = new Def[COUNT];

    static {
        for (int i = 0; i < COUNT; i++) DEFS[i] = new Def();
        Def d;
        d = DEFS[COMBAT];
        d.paths.add(ellipse(12, 12, 7, 7));
        d.paths.add(line(12, 2.5, 12, 7));
        d.paths.add(line(12, 17, 12, 21.5));
        d.paths.add(line(2.5, 12, 7, 12));
        d.paths.add(line(17, 12, 21.5, 12));
        d.paths.add(ellipse(12, 12, 1.6, 1.6).filled(0));
        d = DEFS[PLAYER];
        d.paths.add(ellipse(12, 7.4, 3.8, 3.8));
        d.paths.add(new Path().m(4.5, 20.5).c(4.5, 16, 8, 13.8, 12, 13.8).c(16, 13.8, 19.5, 16, 19.5, 20.5));
        d = DEFS[MOVEMENT];
        d.paths.add(line(12, 3, 12, 21));
        d.paths.add(line(3, 12, 21, 12));
        d.paths.add(poly(false, 8.6, 6.4, 12, 3, 15.4, 6.4));
        d.paths.add(poly(false, 8.6, 17.6, 12, 21, 15.4, 17.6));
        d.paths.add(poly(false, 6.4, 8.6, 3, 12, 6.4, 15.4));
        d.paths.add(poly(false, 17.6, 8.6, 21, 12, 17.6, 15.4));
        d = DEFS[RENDER];
        d.paths.add(new Path().m(2.5, 12).c(5.2, 7.4, 8.4, 5.4, 12, 5.4).c(15.6, 5.4, 18.8, 7.4, 21.5, 12)
            .c(18.8, 16.6, 15.6, 18.6, 12, 18.6).c(8.4, 18.6, 5.2, 16.6, 2.5, 12).close());
        d.paths.add(ellipse(12, 12, 3.2, 3.2));
        d = DEFS[WORLD];
        d.paths.add(ellipse(12, 12, 9, 9));
        d.paths.add(ellipse(12, 12, 4, 9));
        d.paths.add(line(3.4, 9, 20.6, 9));
        d.paths.add(line(3.4, 15, 20.6, 15));
        d = DEFS[MISC];
        for (double x : new double[] {4, 13.4}) {
            for (double y : new double[] {4, 13.4}) d.paths.add(rrect(x, y, 6.6, 6.6, 2.4));
        }
        d = DEFS[SLIDERS];
        double[][] rows = {{6.5, 15}, {12, 8}, {17.5, 13}};
        for (double[] r : rows) {
            d.paths.add(line(3.5, r[0], 20.5, r[0]));
            d.cuts.add(new double[] {r[1], r[0], 3.9});
        }
        for (double[] r : rows) d.paths.add(ellipse(r[1], r[0], 2.6, 2.6).filled(0));
        d = DEFS[STAR];
        Path star = new Path();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5, rr = i % 2 == 0 ? 9.2 : 4.1;
            star.m(12 + rr * Math.cos(a), 12.8 + rr * Math.sin(a));
        }
        star.filled(0.8);
        d.paths.add(star);
        DEFS[AUTOPILOT].paths.add(poly(true, 12, 3, 19.5, 20.5, 12, 16.2, 4.5, 20.5));
        d = DEFS[SEARCH];
        d.paths.add(ellipse(10.5, 10.5, 6.5, 6.5));
        d.paths.add(line(15.4, 15.4, 20.5, 20.5));
        DEFS[DOWN].paths.add(poly(false, 6, 9.5, 12, 15.5, 18, 9.5));
        DEFS[RIGHT].paths.add(poly(false, 9.5, 6, 15.5, 12, 9.5, 18));
        DEFS[LEFT].paths.add(poly(false, 14.5, 6, 8.5, 12, 14.5, 18));
        d = DEFS[CLOSE];
        d.paths.add(line(6, 6, 18, 18));
        d.paths.add(line(18, 6, 6, 18));
        DEFS[CHECK].paths.add(poly(false, 5, 12.5, 10, 17.5, 19, 7));
        d = DEFS[PLUS];
        d.paths.add(line(12, 5, 12, 19));
        d.paths.add(line(5, 12, 19, 12));
        d = DEFS[PALETTE];
        d.paths.add(new Path().m(12, 3).c(17, 3, 21, 6.6, 21, 11).c(21, 14, 18.6, 15.4, 16, 15.4).c(13.8, 15.4, 13.4, 17, 14, 18.4).c(14.6, 20, 13.6, 21, 12, 21).c(7, 21, 3, 17, 3, 12).c(3, 7, 7, 3, 12, 3).close());
        for (double[] c : new double[][] {{7.4, 12.4}, {9.6, 7.8}, {14.8, 7.6}}) d.paths.add(ellipse(c[0], c[1], 1.5, 1.5).filled(0));
        DEFS[SAVE].paths.add(poly(true, 6, 3.5, 18, 3.5, 18, 20.5, 12, 16, 6, 20.5));
        d = DEFS[UNDO];
        d.paths.add(poly(false, 8, 4.5, 4, 8.5, 8, 12.5));
        d.paths.add(new Path().m(4, 8.5).l(14, 8.5).c(18, 8.5, 20.5, 11, 20.5, 14.2).c(20.5, 17.4, 18, 19.8, 14.4, 19.8).l(9, 19.8));
        d = DEFS[PLACE];
        d.paths.add(new Path().m(12, 21).c(8, 16.4, 5.5, 13.4, 5.5, 9.8).c(5.5, 6, 8.4, 3, 12, 3).c(15.6, 3, 18.5, 6, 18.5, 9.8).c(18.5, 13.4, 16, 16.4, 12, 21).close());
        d.paths.add(ellipse(12, 9.8, 2.3, 2.3));
        DEFS[MINUS].paths.add(line(5, 12, 19, 12));
    }

    private static double segDist(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
        double qx = ax + t * dx - px, qy = ay + t * dy - py;
        return Math.sqrt(qx * qx + qy * qy);
    }

    /** Distance to the path's outline, negative inside when the path is filled. */
    private static double dist(Path p, double x, double y) {
        double best = Double.MAX_VALUE;
        int n = p.pts.size();
        int segs = p.closed ? n : n - 1;
        boolean inside = false;
        for (int i = 0; i < segs; i++) {
            double[] a = p.pts.get(i), b = p.pts.get((i + 1) % n);
            best = Math.min(best, segDist(x, y, a[0], a[1], b[0], b[1]));
            if (p.fill && ((a[1] > y) != (b[1] > y)) && x < (b[0] - a[0]) * (y - a[1]) / (b[1] - a[1]) + a[0]) inside = !inside;
        }
        if (p.fill) return (inside ? -best : best) - p.sw / 2;
        return best - p.sw / 2;
    }

    private static final Map<Integer, int[]> CACHE = new HashMap<>();

    /** Coverage 0..255 for a size x size square. */
    private static int[] mask(int id, int px) {
        int key = id * 100000 + px;
        int[] m = CACHE.get(key);
        if (m != null) return m;
        Def d = DEFS[id];
        double scale = px / 24.0;
        m = new int[px * px];
        for (int j = 0; j < px; j++) {
            for (int i = 0; i < px; i++) {
                double x = (i + 0.5) / scale, y = (j + 0.5) / scale;
                double stroke = Double.MAX_VALUE, fill = Double.MAX_VALUE;
                for (Path p : d.paths) {
                    double v = dist(p, x, y);
                    if (p.fill) fill = Math.min(fill, v);
                    else stroke = Math.min(stroke, v);
                }
                for (double[] c : d.cuts) {
                    double hole = Math.hypot(x - c[0], y - c[1]) - c[2];
                    stroke = Math.max(stroke, -hole);
                }
                double v = Math.min(stroke, fill) * scale;
                double cov = Math.max(0, Math.min(1, 0.5 - v));
                m[j * px + i] = (int) Math.round(cov * 255);
            }
        }
        CACHE.put(key, m);
        return m;
    }

    /** Draws icon {@code id} into a size x size device-pixel square at (x, y). */
    public static void draw(Shapes.Sink sink, int id, int x, int y, int size, int argb) {
        if (id < 0 || id >= COUNT || size < 4) return;
        int[] m = mask(id, size);
        int baseA = argb >>> 24;
        int rgb = argb & 0x00FFFFFF;
        for (int j = 0; j < size; j++) {
            int i = 0;
            while (i < size) {
                int cov = m[j * size + i];
                if (cov == 0) {
                    i++;
                    continue;
                }
                int e = i + 1;
                while (e < size && m[j * size + e] == cov) e++;
                int a = (baseA * cov + 127) / 255;
                if (a > 0) sink.quad(x + i, y + j, e - i, 1, (a << 24) | rgb);
                i = e;
            }
        }
    }
}
