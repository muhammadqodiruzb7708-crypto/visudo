package dev.visudo.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Chooses which creature to attack. Contains no game classes. */
public final class Targeting {
    public enum Order {
        DISTANCE, HEALTH, ANGLE
    }

    /** A creature as seen from the player: id, distance (blocks), health, angle from the view direction (degrees). */
    public record Cand(int id, double distance, double health, double angle, boolean player) {
    }

    private Targeting() {
    }

    /**
     * The creatures within {@code range} and inside the view cone of {@code fov} degrees (360 = all around), best first.
     * Players come first when {@code playersFirst}; ties go to the nearer one, then the lower id, so the order is stable.
     */
    public static List<Cand> select(List<Cand> in, double range, double fov, Order order, boolean playersFirst) {
        List<Cand> out = new ArrayList<>();
        for (Cand c : in) {
            if (c.distance() <= range && (fov >= 360 || c.angle() <= fov / 2)) out.add(c);
        }
        Comparator<Cand> byKey = switch (order) {
            case DISTANCE -> Comparator.comparingDouble(Cand::distance);
            case HEALTH -> Comparator.comparingDouble(Cand::health);
            case ANGLE -> Comparator.comparingDouble(Cand::angle);
        };
        Comparator<Cand> cmp = byKey.thenComparingDouble(Cand::distance).thenComparingInt(Cand::id);
        if (playersFirst) cmp = Comparator.comparing((Cand c) -> !c.player()).thenComparing(cmp);
        out.sort(cmp);
        return out;
    }

    /** True when the attack cooldown has recovered enough (0..1) for a full strength hit. */
    public static boolean ready(double strength, double need) {
        return strength >= need;
    }

    /** Smallest angle between the current heading and a wanted one, in degrees, 0..180. */
    public static double angleBetween(double fromYaw, double toYaw) {
        double d = Math.abs((toYaw - fromYaw) % 360.0);
        return d > 180 ? 360 - d : d;
    }
}
