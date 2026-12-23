package dev.visudo.core;

/**
 * What to do with a mace, an axe and a spear against one target, one tick at a time. Three ways to fight:
 * <ul>
 * <li>{@link Mode#SMASH}: hit with the mace while falling onto the target (the smash bonus grows with the fall);</li>
 * <li>{@link Mode#AXE}: a target that holds up a shield is hit with an axe first (an axe puts the shield out of use for
 * a few seconds), then with the mace;</li>
 * <li>{@link Mode#SPEAR}: as AXE, and on the way down the spear is held out (its charge hits whatever is in front while
 * you fall), and at the last moment, within reach, the mace takes over for the smash.</li>
 * </ul>
 * The plan only chooses; the caller does the ordinary things (select a slot, hold use, attack), and never from farther
 * than the game's own reach. Contains no game classes.
 */
public final class MacePlan {
    public enum Mode {
        SMASH("Oddiy"), AXE("Bolta + mace"), SPEAR("Nayza + mace");

        public final String title;

        Mode(String title) {
            this.title = title;
        }

        public static Mode ofTitle(String t) {
            for (Mode m : values()) if (m.title.equals(t)) return m;
            return SMASH;
        }
    }

    public enum Item {
        NONE, MACE, AXE, SPEAR
    }

    /** The smash bonus needs a fall of more than 1.5 blocks in the game. */
    public static final double SMASH_FALL = 1.5;
    /** How long a shield stays out of use after an axe hit (ticks); the plan trusts this much. */
    public static final int SHIELD_DOWN_TICKS = 100;

    /**
     * @param distance  from the eyes to the target's hit box (blocks)
     * @param reach     the reach to use (never more than the game allows)
     * @param fall      blocks fallen so far (the game's fall distance)
     * @param vy        vertical speed in blocks per tick (negative = falling)
     * @param ready     attack cooldown recovered, 0..1
     * @param sinceAxe  ticks since our last axe hit, or -1 when there was none
     * @param diveRange how far away a dive with the spear may start
     * @param groundHits whether the mace may also hit when not falling (once its cooldown is back)
     */
    public record Input(Mode mode, boolean hasMace, boolean hasAxe, boolean hasSpear, boolean blocking, double distance, double reach,
                        double fall, double vy, double ready, int sinceAxe, double diveRange, boolean groundHits) {
    }

    /**
     * @param hold   which item should be in the hand (NONE: leave the hand alone)
     * @param attack hit now with that item
     * @param charge hold the use key (the spear charge)
     */
    public record Decision(Item hold, boolean attack, boolean charge, String note) {
        static final Decision IDLE = new Decision(Item.NONE, false, false, "kutmoqda");
    }

    private MacePlan() {
    }

    public static boolean canSmash(double fall) {
        return fall > SMASH_FALL;
    }

    public static Decision decide(Input in) {
        boolean inReach = in.distance() <= in.reach();
        boolean falling = in.vy() < -0.08 && in.fall() > 0.3;
        if (!inReach) {
            if (in.mode() == Mode.SPEAR && in.hasSpear() && falling && in.distance() <= in.diveRange()) {
                return new Decision(Item.SPEAR, false, true, "nayza bilan tushmoqda");
            }
            return Decision.IDLE;
        }
        boolean shieldDown = in.sinceAxe() >= 0 && in.sinceAxe() <= SHIELD_DOWN_TICKS;
        if (in.mode() != Mode.SMASH && in.blocking() && !shieldDown && in.hasAxe()) {
            return new Decision(Item.AXE, in.ready() >= 0.9, false, "qalqonni bolta bilan sindirmoqda");
        }
        if (!in.hasMace()) return Decision.IDLE;
        if (canSmash(in.fall())) {
            // the smash bonus is added after the cooldown scaling, so the mace can hit the moment it is in the hand
            return new Decision(Item.MACE, true, false, "mace bilan yerga urmoqda");
        }
        if (in.groundHits() || (in.mode() != Mode.SMASH && shieldDown)) {
            return new Decision(Item.MACE, in.ready() >= 0.95, false, "mace bilan urmoqda");
        }
        return Decision.IDLE;
    }
}
