package dev.visudo.menu;

/**
 * Where the finished menu picture is shown while it opens: moved by (dx, dy) as a fraction of the screen, scaled about
 * the middle and faded. The GPU does this, so the animation costs no repainting.
 */
public record Motion(double dx, double dy, double scale, double alpha) {
    public static final Motion STILL = new Motion(0, 0, 1, 1);
    private static final double MS = 260;

    public static Motion at(Style.Anim anim, long elapsedMs) {
        double t = Math.max(0, Math.min(1, elapsedMs / MS));
        if (anim == Style.Anim.NONE || t >= 1) return STILL;
        double u = 1 - t, out = 1 - u * u * u * u; // quartic ease out
        double back = 1 + 2.7 * -u * u * u + 1.7 * u * u; // overshoots a little, then settles
        double fade = Math.min(1, t * 1.8);
        return switch (anim) {
            case SLIDE -> new Motion(-(1 - out) * 0.12, 0, 1, fade);
            case DROP -> new Motion(0, -(1 - out) * 0.14, 1, fade);
            case ZOOM -> new Motion(0, 0, 0.88 + 0.12 * out, fade);
            case BOUNCE -> new Motion(0, 0, 0.8 + 0.2 * back, fade);
            default -> new Motion(0, 0, 1, out);
        };
    }
}
