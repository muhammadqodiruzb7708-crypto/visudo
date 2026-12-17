package dev.visudo.army;

/** How long a worker needs to break a block. A worker always has the right tool, so only hardness counts. */
public final class BreakTime {
    private BreakTime() {
    }

    /** Ticks to break a block of this hardness, or -1 when it cannot be broken (bedrock and the like). */
    public static int ticks(float hardness) {
        if (hardness < 0) return -1;
        return Math.max(2, (int) Math.ceil(hardness * 30.0 / 8.0));
    }
}
