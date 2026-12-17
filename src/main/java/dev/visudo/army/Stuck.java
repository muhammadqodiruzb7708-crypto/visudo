package dev.visudo.army;

/** Notices a unit that wants to move but does not get anywhere. */
public final class Stuck {
    private final int window;
    private final double minMove;
    private boolean armed;
    private long anchorTick;
    private double ax, az;

    public Stuck(int windowTicks, double minMove) {
        this.window = windowTicks;
        this.minMove = minMove;
    }

    public void reset() {
        armed = false;
    }

    /** True once per window when the unit moved less than the minimum since the last check. */
    public boolean check(long tick, double x, double z) {
        if (!armed) {
            armed = true;
            anchorTick = tick;
            ax = x;
            az = z;
            return false;
        }
        if (tick - anchorTick < window) return false;
        boolean stuck = Math.hypot(x - ax, z - az) < minMove;
        anchorTick = tick;
        ax = x;
        az = z;
        return stuck;
    }
}
