package dev.visudo.core;

import java.util.List;

/** Picks the best end crystal to place or break. Contains no game classes. */
public final class CrystalPlan {
    /** One crystal that could be placed or broken: the damage it does to the target and to ourselves. */
    public record Option(int id, double target, double self) {
    }

    private CrystalPlan() {
    }

    /** The damage a crystal must do to be worth it. A target that is nearly dead is worth a weak hit (face place). */
    public static double minDamage(double base, double faceBelowHealth, double targetHealth) {
        if (faceBelowHealth > 0 && targetHealth <= faceBelowHealth) return Math.min(base, 1.0);
        return base;
    }

    /**
     * The index of the best option, or -1. An option is never taken when it hurts us more than {@code maxSelf} or
     * could bring us down to a heart or less. It must do {@code minDamage} to the target, unless it kills the target.
     * The best does the most damage to the target, with our own damage counted at half weight.
     */
    public static int best(List<Option> options, double minDamage, double maxSelf, double selfHealth, double targetHealth) {
        int bestIndex = -1;
        double bestScore = -Double.MAX_VALUE;
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            if (o.self() > maxSelf || o.self() >= selfHealth - 2.0) continue;
            boolean kills = o.target() >= targetHealth;
            if (o.target() < minDamage && !kills) continue;
            double score = o.target() - 0.5 * o.self() + (kills ? 1000.0 : 0.0);
            if (score > bestScore + 1e-9 || (Math.abs(score - bestScore) <= 1e-9 && bestIndex >= 0 && o.self() < options.get(bestIndex).self())) {
                bestScore = score;
                bestIndex = i;
            }
        }
        return bestIndex;
    }
}
