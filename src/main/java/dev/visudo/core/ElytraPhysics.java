package dev.visudo.core;

/**
 * The gliding rules of the game (what an elytra does to the velocity each tick), written down so they can be run
 * forwards and backwards. {@link #afterTick} is the velocity the game moves the player by in one tick;
 * {@link #solve} finds the velocity to start the tick with so that the game moves the player by exactly the wanted
 * step. Setting the velocity that way once per tick steers a glide without touching the game's own movement code.
 */
public final class ElytraPhysics {
    /** The drag the game multiplies in at the end of every glide tick. */
    public static final V3 DRAG = new V3(0.99, 0.98, 0.99);

    private ElytraPhysics() {
    }

    /** The direction a player looks in (length 1). Yaw 0 looks along +z, yaw -90 along +x, pitch -90 straight up. */
    public static V3 look(double yawDeg, double pitchDeg) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        double c = Math.cos(pitch);
        return new V3(-Math.sin(yaw) * c, -Math.sin(pitch), Math.cos(yaw) * c);
    }

    /** The rules before the drag: gravity, the push from looking down, the lift from looking up, and the turn towards the look direction. */
    public static V3 rules(V3 delta, V3 look, double pitchRad, double gravity) {
        double d0 = Math.sqrt(look.x() * look.x() + look.z() * look.z());
        double d1 = delta.horizontal();
        double d3 = Math.cos(pitchRad) * Math.cos(pitchRad);
        double x = delta.x(), y = delta.y(), z = delta.z();
        y += gravity * (-1.0 + d3 * 0.75);
        if (y < 0.0 && d0 > 0.0) {
            double k = y * -0.1 * d3;
            x += look.x() * k / d0;
            y += k;
            z += look.z() * k / d0;
        }
        if (pitchRad < 0.0 && d0 > 0.0) {
            double k = d1 * -Math.sin(pitchRad) * 0.04;
            x += -look.x() * k / d0;
            y += k * 3.2;
            z += -look.z() * k / d0;
        }
        if (d0 > 0.0) {
            x += (look.x() / d0 * d1 - x) * 0.1;
            z += (look.z() / d0 * d1 - z) * 0.1;
        }
        return new V3(x, y, z);
    }

    /** The step the game takes in one glide tick when the tick starts with this velocity. */
    public static V3 afterTick(V3 delta, V3 look, double pitchRad, double gravity) {
        V3 r = rules(delta, look, pitchRad, gravity);
        return new V3(r.x() * DRAG.x(), r.y() * DRAG.y(), r.z() * DRAG.z());
    }

    /**
     * The velocity to start a tick with so that {@link #afterTick} returns {@code move}. Found by iterating, because
     * the rules cannot be turned around in one formula; 120 rounds are far more than needed in practice.
     */
    public static V3 solve(V3 move, V3 look, double pitchRad, double gravity) {
        V3 delta = new V3(move.x() / DRAG.x(), move.y() / DRAG.y(), move.z() / DRAG.z());
        V3 best = delta;
        double bestErr = Double.MAX_VALUE;
        for (int i = 0; i < 120; i++) {
            V3 got = afterTick(delta, look, pitchRad, gravity);
            V3 err = move.minus(got);
            double e = err.length();
            if (e < bestErr) {
                bestErr = e;
                best = delta;
            }
            if (e < 1e-10) break;
            delta = delta.plus(new V3(err.x() / DRAG.x(), err.y() / DRAG.y(), err.z() / DRAG.z()));
        }
        return best;
    }

    /** How far {@code move} is from what {@link #solve} could reach (0 = exact). For tests and diagnostics. */
    public static double residual(V3 move, V3 look, double pitchRad, double gravity) {
        return afterTick(solve(move, look, pitchRad, gravity), look, pitchRad, gravity).minus(move).length();
    }
}
