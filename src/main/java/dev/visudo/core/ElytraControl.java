package dev.visudo.core;

/** The steering side of elytra flight: from pressed keys to a wanted velocity, with gentle changes and braking before walls. */
public final class ElytraControl {
    private ElytraControl() {
    }

    /**
     * The velocity the keys ask for. {@code forward} and {@code vertical} are -1, 0 or 1; {@code strafe} is 1 for
     * left. With {@code followPitch} forward goes where the player looks (up and down too), otherwise it stays level.
     * The result is never longer than the larger of the two speeds.
     */
    public static V3 desired(V3 look, double yawDeg, int forward, int strafe, int vertical, double speed, double vspeed, boolean followPitch) {
        double yaw = Math.toRadians(yawDeg);
        V3 level = new V3(-Math.sin(yaw), 0, Math.cos(yaw));
        V3 left = new V3(Math.cos(yaw), 0, Math.sin(yaw));
        V3 fwd = followPitch ? look.unit() : level;
        V3 h = fwd.times(forward).plus(left.times(strafe));
        if (h.length() > 1) h = h.unit();
        V3 v = h.times(speed).plus(new V3(0, vertical * vspeed, 0));
        double cap = Math.max(speed, vspeed);
        return v.length() > cap ? v.unit().times(cap) : v;
    }

    /** Moves {@code cur} towards {@code target} by at most {@code accel} blocks per tick. */
    public static V3 approach(V3 cur, V3 target, double accel) {
        V3 d = target.minus(cur);
        double l = d.length();
        return l <= accel ? target : cur.plus(d.times(accel / l));
    }

    /**
     * The fastest speed (blocks per tick) allowed when {@code free} blocks of clear air lie ahead: it shrinks to zero
     * 1.5 blocks before the obstacle, so the player eases to a halt instead of hitting it.
     */
    public static double brakeLimit(double free, double speed) {
        return Math.min(speed, Math.max(0, (free - 1.5) / 6.0));
    }
}
