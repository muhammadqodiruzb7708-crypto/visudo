package dev.visudo.core;

/** Which hotbar slot to hold instead of a tool that is about to break. */
public final class ToolWear {
    /** Uses left of a slot that holds nothing. */
    public static final int EMPTY = Integer.MAX_VALUE;
    /** Uses left of an item that never wears out (blocks, food). */
    public static final int NO_WEAR = Integer.MAX_VALUE - 1;

    private ToolWear() {
    }

    /** True for a tool with {@code limit} uses or fewer. */
    public static boolean low(int usesLeft, int limit) {
        return usesLeft <= limit;
    }

    /** The empty slot if there is one, else an item that does not wear, else the healthiest tool; -1 when all are low. */
    public static int safeSlot(int[] usesLeft, int limit) {
        int best = -1;
        for (int i = 0; i < usesLeft.length; i++) {
            if (!low(usesLeft[i], limit) && (best < 0 || usesLeft[i] > usesLeft[best])) best = i;
        }
        return best;
    }
}
