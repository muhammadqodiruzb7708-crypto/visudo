package dev.visudo.core;

/** Direction and distance helpers for the screen markers. Angles follow Minecraft: yaw 0 looks south, 90 west, 180 north, -90 east. */
public final class Bearing {
    private Bearing() {
    }

    /** The yaw that looks from the origin toward a point dx east and dz south of it. */
    public static double yawTo(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Wraps an angle to -180 (inclusive) .. 180 (exclusive). */
    public static double wrap(double degrees) {
        double d = degrees % 360.0;
        if (d >= 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return d;
    }

    /** How far to the right (positive) or left (negative) a target lies from where the player looks. */
    public static double relative(double targetYaw, double playerYaw) {
        return wrap(targetYaw - playerYaw);
    }

    /** Short Uzbek word for the side a target is on, from a relative angle. */
    public static String side(double rel) {
        double a = Math.abs(wrap(rel));
        boolean right = wrap(rel) > 0;
        if (a < 22.5) return "oldinda";
        if (a < 67.5) return right ? "o'ng-old" : "chap-old";
        if (a < 112.5) return right ? "o'ngda" : "chapda";
        if (a < 157.5) return right ? "o'ng-orqa" : "chap-orqa";
        return "orqada";
    }

    /** Cardinal letter for a yaw: SH (north), SQ (east), J (south), G' (west). */
    public static String cardinal(double yaw) {
        double y = wrap(yaw);
        if (y >= -45 && y < 45) return "J";
        if (y >= 45 && y < 135) return "G'";
        if (y >= -135 && y < -45) return "SQ";
        return "SH";
    }

    /** Full Uzbek name of the way a yaw faces. */
    public static String cardinalName(double yaw) {
        switch (cardinal(yaw)) {
            case "J": return "Janub";
            case "G'": return "G'arb";
            case "SQ": return "Sharq";
            default: return "Shimol";
        }
    }

    /** "12 m, o'ngda, 5 pastda" for a target at (dx, dy, dz) from a player who looks along playerYaw. */
    public static String describe(double dx, double dy, double dz, double playerYaw) {
        double flat = Math.sqrt(dx * dx + dz * dz);
        StringBuilder b = new StringBuilder();
        b.append(Math.round(Math.sqrt(flat * flat + dy * dy))).append(" m");
        if (flat >= 2) b.append(", ").append(side(relative(yawTo(dx, dz), playerYaw)));
        long v = Math.round(Math.abs(dy));
        if (v >= 3) b.append(", ").append(v).append(dy < 0 ? " pastda" : " tepada");
        return b.toString();
    }
}
