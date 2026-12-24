package dev.visudo.core.physics;

import dev.visudo.core.sim.BoxBuffer;
import dev.visudo.core.sim.SimWorld;

/**
 * Ender marvarid uchishi (ThrowableProjectile.tick): har tikda v.y -= 0.03, v *= 0.99, keyin pos += v.
 * Harakat kesmasi birinchi qutiga urilganda uchish tugaydi.
 */
public final class Ballistics {
    public static final double GRAVITY = 0.03, DRAG = 0.99, SPEED = 1.5;
    public static final int MAX_TICKS = 160;

    /** {@code top} true: blokning ustki yuziga qo'ndi (turish mumkin bo'lgan joy). */
    public record Hit(double x, double y, double z, int ticks, boolean top) {
    }

    private final BoxBuffer boxes = new BoxBuffer();
    private final double[] path = new double[MAX_TICKS * 3];
    private int length;

    public int length() {
        return length;
    }

    public double[] path() {
        return path;
    }

    /** O'yinchi qaragan tomonga otilgan marvaridning boshlang'ich tezligi: {vx, vy, vz}. */
    public static double[] launch(double yaw, double pitch) {
        double ya = Math.toRadians(yaw), pi = Math.toRadians(pitch);
        return new double[] {-Math.sin(ya) * Math.cos(pi) * SPEED, -Math.sin(pi) * SPEED, Math.cos(ya) * Math.cos(pi) * SPEED};
    }

    /** Qayerga urilishi; {@link #MAX_TICKS} ichida hech narsaga urilmasa null. */
    public Hit fly(double x, double y, double z, double vx, double vy, double vz, SimWorld world) {
        length = 0;
        for (int t = 1; t <= MAX_TICKS; t++) {
            vy -= GRAVITY;
            vx *= DRAG;
            vy *= DRAG;
            vz *= DRAG;
            boxes.clear();
            world.collisions(Math.min(x, x + vx), Math.min(y, y + vy), Math.min(z, z + vz),
                Math.max(x, x + vx), Math.max(y, y + vy), Math.max(z, z + vz), boxes);
            double best = 2;
            int face = -1;
            for (int i = 0; i < boxes.size(); i++) {
                double enter = 0, exit = 1;
                int axisHit = -1;
                for (int a = 0; a < 3; a++) {
                    double o = a == 0 ? x : a == 1 ? y : z, d = a == 0 ? vx : a == 1 ? vy : vz;
                    double lo = boxes.get(i, a), hi = boxes.get(i, a + 3);
                    if (Math.abs(d) < 1e-12) {
                        if (o < lo || o > hi) exit = -1;
                        continue;
                    }
                    double near = ((d > 0 ? lo : hi) - o) / d, far = ((d > 0 ? hi : lo) - o) / d;
                    if (near > enter) {
                        enter = near;
                        axisHit = a;
                    }
                    exit = Math.min(exit, far);
                }
                if (enter <= exit && enter < best && axisHit >= 0) {
                    best = enter;
                    face = axisHit;
                }
            }
            double step = face >= 0 ? best : 1;
            x += vx * step;
            y += vy * step;
            z += vz * step;
            path[length * 3] = x;
            path[length * 3 + 1] = y;
            path[length * 3 + 2] = z;
            length++;
            if (face >= 0) return new Hit(x, y, z, t, face == 1 && vy < 0);
        }
        return null;
    }
}
