package dev.visudo.menu;

import java.util.Arrays;

/**
 * A software pixel buffer (premultiplied ARGB) that the menu is composed into. Everything the menu draws ends up here and is
 * uploaded to the game as one texture, so the result never depends on how the game orders its own draw calls.
 * Only the area touched in the last frame is cleared, and only that area is reported by {@link #dirty()}.
 */
public final class Canvas implements Shapes.Sink {
    public int[] px = new int[0];
    public int w, h;
    private int dx0, dy0, dx1, dy1; // area touched in this frame (x1, y1 exclusive); empty when dx0 >= dx1
    private int cx0, cy0, cx1, cy1; // active clip

    /** Starts a frame of the given size: clears what the last frame drew and resets the clip. */
    public void begin(int width, int height) {
        if (width != w || height != h || px.length != width * height) {
            px = new int[Math.max(0, width * height)];
            w = width;
            h = height;
        } else if (dx0 < dx1 && dy0 < dy1) {
            for (int y = dy0; y < dy1; y++) Arrays.fill(px, y * w + dx0, y * w + dx1, 0);
        }
        dx0 = Integer.MAX_VALUE;
        dy0 = Integer.MAX_VALUE;
        dx1 = Integer.MIN_VALUE;
        dy1 = Integer.MIN_VALUE;
        unclip();
    }

    /** The area drawn into since {@link #begin}, as {x0, y0, x1, y1}, or null when nothing was drawn. */
    public int[] dirty() {
        if (dx0 >= dx1 || dy0 >= dy1) return null;
        return new int[]{dx0, dy0, dx1, dy1};
    }

    public void clip(int x0, int y0, int x1, int y1) {
        cx0 = Math.max(0, x0);
        cy0 = Math.max(0, y0);
        cx1 = Math.min(w, x1);
        cy1 = Math.min(h, y1);
    }

    public void unclip() {
        cx0 = 0;
        cy0 = 0;
        cx1 = w;
        cy1 = h;
    }

    private void touch(int x0, int y0, int x1, int y1) {
        if (x0 < dx0) dx0 = x0;
        if (y0 < dy0) dy0 = y0;
        if (x1 > dx1) dx1 = x1;
        if (y1 > dy1) dy1 = y1;
    }

    private static int div255(int v) {
        return ((v + 128) * 257) >>> 16;
    }

    /** Reciprocals for turning premultiplied colour back into straight colour without dividing per pixel. */
    private static final int[] INV = new int[256];

    static {
        for (int a = 1; a < 256; a++) INV[a] = (255 << 16) / a;
    }

    /** Straight ARGB to premultiplied ARGB. */
    public static int premultiply(int argb) {
        int a = argb >>> 24;
        if (a == 255) return argb;
        if (a == 0) return 0;
        return (a << 24) | (div255(((argb >> 16) & 255) * a) << 16) | (div255(((argb >> 8) & 255) * a) << 8) | div255((argb & 255) * a);
    }

    /** Premultiplied ARGB (what the canvas holds) to straight ARGB (what the game wants). */
    public static int straight(int p) {
        int a = p >>> 24;
        if (a == 255 || a == 0) return a == 0 ? 0 : p;
        int inv = INV[a];
        int r = Math.min(255, (((p >> 16) & 255) * inv + 32768) >>> 16);
        int g = Math.min(255, (((p >> 8) & 255) * inv + 32768) >>> 16);
        int b = Math.min(255, ((p & 255) * inv + 32768) >>> 16);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** d * (255 - sa) / 255 on all four channels at once. */
    private static int fade(int d, int ia) {
        int rb = (d & 0x00FF00FF) * ia + 0x00800080;
        rb = ((rb + ((rb >>> 8) & 0x00FF00FF)) >>> 8) & 0x00FF00FF;
        int ag = ((d >>> 8) & 0x00FF00FF) * ia + 0x00800080;
        ag = ((ag + ((ag >>> 8) & 0x00FF00FF)) >>> 8) & 0x00FF00FF;
        return (ag << 8) | rb;
    }

    /** A solid or translucent rectangle (the Shapes sink). Straight ARGB in. */
    @Override
    public void quad(int x, int y, int qw, int qh, int argb) {
        int sa = argb >>> 24;
        if (sa == 0) return;
        int x0 = Math.max(x, cx0), y0 = Math.max(y, cy0), x1 = Math.min(x + qw, cx1), y1 = Math.min(y + qh, cy1);
        if (x0 >= x1 || y0 >= y1) return;
        touch(x0, y0, x1, y1);
        if (sa == 255) {
            for (int j = y0; j < y1; j++) Arrays.fill(px, j * w + x0, j * w + x1, argb);
            return;
        }
        int ps = premultiply(argb);
        int ia = 255 - sa;
        for (int j = y0; j < y1; j++) {
            int end = j * w + x1;
            for (int i = j * w + x0; i < end; i++) px[i] = ps + fade(px[i], ia);
        }
    }

    /** A coverage mask (one byte per pixel, row-major) tinted with argb, with its top-left corner at (x, y). */
    public void mask(byte[] cov, int mw, int mh, int x, int y, int argb) {
        int ca = argb >>> 24;
        if (ca == 0 || mw <= 0 || mh <= 0) return;
        int x0 = Math.max(x, cx0), y0 = Math.max(y, cy0), x1 = Math.min(x + mw, cx1), y1 = Math.min(y + mh, cy1);
        if (x0 >= x1 || y0 >= y1) return;
        touch(x0, y0, x1, y1);
        int sr = (argb >> 16) & 255, sg = (argb >> 8) & 255, sb = argb & 255;
        for (int j = y0; j < y1; j++) {
            int mi = (j - y) * mw + (x0 - x);
            int pi = j * w + x0;
            for (int i = x0; i < x1; i++, mi++, pi++) {
                int c = cov[mi] & 255;
                if (c == 0) continue;
                int a = ca == 255 ? c : div255(c * ca);
                if (a == 0) continue;
                int ps = (a << 24) | (div255(sr * a) << 16) | (div255(sg * a) << 8) | div255(sb * a);
                px[pi] = ps + fade(px[pi], 255 - a);
            }
        }
    }

    /**
     * An anti-aliased line with round ends. {@code thickness} is in pixels, colour is straight ARGB. Only a narrow band
     * around the line is visited, so long lines stay cheap.
     */
    public void line(double x0, double y0, double x1, double y1, double thickness, int argb) {
        int ca = argb >>> 24;
        if (ca == 0 || thickness <= 0 || Double.isNaN(x0 + y0 + x1 + y1)) return;
        double half = thickness / 2, pad = half + 1.5;
        int ix0 = Math.max((int) Math.floor(Math.min(x0, x1) - pad), cx0), iy0 = Math.max((int) Math.floor(Math.min(y0, y1) - pad), cy0);
        int ix1 = Math.min((int) Math.ceil(Math.max(x0, x1) + pad), cx1), iy1 = Math.min((int) Math.ceil(Math.max(y0, y1) + pad), cy1);
        if (ix0 >= ix1 || iy0 >= iy1) return;
        double dx = x1 - x0, dy = y1 - y0, len2 = dx * dx + dy * dy;
        boolean xMajor = Math.abs(dx) >= Math.abs(dy);
        double slope = xMajor ? (dx == 0 ? 0 : dy / dx) : (dy == 0 ? 0 : dx / dy);
        double band = 2 * half + 3;
        int sr = (argb >> 16) & 255, sg = (argb >> 8) & 255, sb = argb & 255;
        int outer0 = xMajor ? ix0 : iy0, outer1 = xMajor ? ix1 : iy1;
        int lo = xMajor ? iy0 : ix0, hi = xMajor ? iy1 : ix1;
        int tx0 = Integer.MAX_VALUE, ty0 = Integer.MAX_VALUE, tx1 = Integer.MIN_VALUE, ty1 = Integer.MIN_VALUE;
        for (int o = outer0; o < outer1; o++) {
            double centre = xMajor ? y0 + (o + 0.5 - x0) * slope : x0 + (o + 0.5 - y0) * slope;
            int from = Math.max(lo, (int) Math.floor(centre - band)), to = Math.min(hi, (int) Math.ceil(centre + band));
            for (int q = from; q < to; q++) {
                int x = xMajor ? o : q, y = xMajor ? q : o;
                double px0 = x + 0.5, py0 = y + 0.5;
                double t = len2 == 0 ? 0 : ((px0 - x0) * dx + (py0 - y0) * dy) / len2;
                t = t < 0 ? 0 : Math.min(t, 1);
                double ex = x0 + t * dx - px0, ey = y0 + t * dy - py0;
                double cov = half + 0.5 - Math.sqrt(ex * ex + ey * ey);
                if (cov <= 0) continue;
                int c = cov >= 1 ? 255 : (int) Math.round(cov * 255);
                int a = ca == 255 ? c : div255(c * ca);
                if (a == 0) continue;
                int pi = y * w + x;
                int ps = (a << 24) | (div255(sr * a) << 16) | (div255(sg * a) << 8) | div255(sb * a);
                px[pi] = ps + fade(px[pi], 255 - a);
                if (x < tx0) tx0 = x;
                if (y < ty0) ty0 = y;
                if (x + 1 > tx1) tx1 = x + 1;
                if (y + 1 > ty1) ty1 = y + 1;
            }
        }
        if (tx0 < tx1) touch(tx0, ty0, tx1, ty1);
    }

    /** A straight-ARGB image with its top-left corner at (x, y). */
    public void image(int[] src, int sw, int sh, int x, int y) {
        if (sw <= 0 || sh <= 0) return;
        int x0 = Math.max(x, cx0), y0 = Math.max(y, cy0), x1 = Math.min(x + sw, cx1), y1 = Math.min(y + sh, cy1);
        if (x0 >= x1 || y0 >= y1) return;
        touch(x0, y0, x1, y1);
        for (int j = y0; j < y1; j++) {
            int si = (j - y) * sw + (x0 - x);
            int pi = j * w + x0;
            for (int i = x0; i < x1; i++, si++, pi++) {
                int s = src[si];
                int a = s >>> 24;
                if (a == 0) continue;
                px[pi] = premultiply(s) + fade(px[pi], 255 - a);
            }
        }
    }

    /** Scales a straight-ARGB image to d x d with area averaging (premultiplied, so soft edges stay clean). */
    public static int[] resize(int[] src, int sw, int sh, int d) {
        int[] out = new int[d * d];
        if (sw == d && sh == d) {
            System.arraycopy(src, 0, out, 0, d * d);
            return out;
        }
        double fx = (double) sw / d, fy = (double) sh / d;
        for (int y = 0; y < d; y++) {
            double sy0 = y * fy, sy1 = (y + 1) * fy;
            for (int x = 0; x < d; x++) {
                double sx0 = x * fx, sx1 = (x + 1) * fx;
                double a = 0, r = 0, g = 0, b = 0, wsum = 0;
                // upscaling: sample at least a 1-pixel wide footprint so edges blend instead of stepping
                double ex = Math.max(0, 1 - (sx1 - sx0)) / 2, ey = Math.max(0, 1 - (sy1 - sy0)) / 2;
                double ax0 = sx0 - ex, ax1 = sx1 + ex, ay0 = sy0 - ey, ay1 = sy1 + ey;
                for (int j = (int) Math.floor(ay0); j < Math.ceil(ay1); j++) {
                    int jj = Math.min(sh - 1, Math.max(0, j));
                    double wy = Math.min(ay1, j + 1) - Math.max(ay0, j);
                    if (wy <= 0) continue;
                    for (int i = (int) Math.floor(ax0); i < Math.ceil(ax1); i++) {
                        int ii = Math.min(sw - 1, Math.max(0, i));
                        double wx = Math.min(ax1, i + 1) - Math.max(ax0, i);
                        if (wx <= 0) continue;
                        double wgt = wx * wy;
                        int p = src[jj * sw + ii];
                        double pa = (p >>> 24) * wgt;
                        a += pa;
                        r += ((p >> 16) & 255) * pa;
                        g += ((p >> 8) & 255) * pa;
                        b += (p & 255) * pa;
                        wsum += wgt;
                    }
                }
                if (a <= 0 || wsum <= 0) continue;
                int oa = (int) Math.round(a / wsum);
                int or = (int) Math.round(r / a), og = (int) Math.round(g / a), ob = (int) Math.round(b / a);
                out[y * d + x] = (Math.min(255, oa) << 24) | (Math.min(255, or) << 16) | (Math.min(255, og) << 8) | Math.min(255, ob);
            }
        }
        return out;
    }
}
