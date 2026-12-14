package dev.visudo.core;

/**
 * The game's explosion damage, step by step: raw blast damage from distance and exposure, then the difficulty scaling
 * (players only), then armor, then the protection enchantments. Contains no game classes.
 */
public final class Blast {
    /** The power of an end crystal explosion. */
    public static final double CRYSTAL_POWER = 6.0;

    private Blast() {
    }

    /**
     * Damage before armor. {@code distance} is from the explosion centre to the creature's feet, {@code exposure} the
     * share of the body the blast can see (0..1). Nothing happens beyond twice the power; inside it even a fully
     * shielded creature takes 1.
     */
    public static double raw(double distance, double exposure, double power) {
        double diameter = power * 2.0;
        double d0 = distance / diameter;
        if (d0 > 1.0) return 0.0;
        double impact = (1.0 - d0) * Math.max(0.0, Math.min(1.0, exposure));
        return (impact * impact + impact) / 2.0 * 7.0 * diameter + 1.0;
    }

    /** 0 peaceful, 1 easy, 2 normal, 3 hard. Only players are scaled. */
    public static double scaleForDifficulty(double damage, int difficulty, boolean player) {
        if (!player) return damage;
        return switch (difficulty) {
            case 0 -> 0.0;
            case 1 -> Math.min(damage / 2.0 + 1.0, damage);
            case 3 -> damage * 1.5;
            default -> damage;
        };
    }

    /** What is left after armor points and armor toughness. */
    public static double afterArmor(double damage, double armor, double toughness) {
        double f = 2.0 + toughness / 4.0;
        double reduction = Math.max(armor * 0.2, Math.min(20.0, armor - damage / f));
        return damage * (1.0 - reduction / 25.0);
    }

    /** What is left after the protection enchantments; {@code epf} is the total protection factor (blast counts double). */
    public static double afterProtection(double damage, double epf) {
        double f = Math.max(0.0, Math.min(20.0, epf));
        return damage * (1.0 - f / 25.0);
    }

    /** Share of sample rays that reached the body, 0..1. */
    public static double exposure(int clear, int total) {
        return total <= 0 ? 0.0 : (double) clear / total;
    }

    /** The whole chain for one creature. */
    public static double toTarget(double distance, double exposure, double armor, double toughness, double epf, int difficulty, boolean player) {
        double d = raw(distance, exposure, CRYSTAL_POWER);
        if (d <= 0) return 0.0;
        d = scaleForDifficulty(d, difficulty, player);
        d = afterArmor(d, armor, toughness);
        return afterProtection(d, epf);
    }
}
