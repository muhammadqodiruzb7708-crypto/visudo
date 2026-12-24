package dev.visudo.core;

/** Decides, once per tick, whether the fishing rod should be used: cast it, reel it in, or wait. */
public final class FishingPlan {
    public enum Action { WAIT, CAST, REEL }

    /** A hook that lies on the ground this long will never catch anything. */
    public static final int STUCK_TICKS = 40;
    private int cooldown, stuck;

    public void reset() {
        cooldown = 0;
        stuck = 0;
    }

    /**
     * @param out      the bobber is out
     * @param biting   a fish is on the bobber right now
     * @param grounded the bobber lies on a block instead of floating
     * @param recast   whether to throw the line again by itself
     * @param pause    ticks to wait after using the rod, at least 1
     */
    public Action tick(boolean out, boolean biting, boolean grounded, boolean recast, int pause) {
        stuck = out && grounded ? stuck + 1 : 0;
        if (cooldown > 0) {
            cooldown--;
            return Action.WAIT;
        }
        Action a = Action.WAIT;
        if (out && (biting || stuck >= STUCK_TICKS)) a = Action.REEL;
        else if (!out && recast) a = Action.CAST;
        if (a != Action.WAIT) {
            cooldown = Math.max(1, pause);
            stuck = 0;
        }
        return a;
    }
}
