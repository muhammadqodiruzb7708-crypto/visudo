package dev.visudo.core;

import java.util.Locale;

/** Tells armor pieces apart by item id (the part after "minecraft:") and ranks them. Contains no game classes. */
public final class Armor {
    public static final int HEAD = 0, CHEST = 1, LEGS = 2, FEET = 3;

    private Armor() {
    }

    /** Which slot a piece goes into (HEAD, CHEST, LEGS, FEET), or -1 if the id is not armor. */
    public static int slot(String path) {
        if (path == null) return -1;
        String p = path.toLowerCase(Locale.ROOT);
        if (p.endsWith("_helmet")) return HEAD;
        if (p.endsWith("_chestplate")) return CHEST;
        if (p.endsWith("_leggings")) return LEGS;
        if (p.endsWith("_boots")) return FEET;
        return -1;
    }

    /** How good the material is, 1 (leather) to 8 (netherite). Unknown materials rank lowest (0). */
    public static int tier(String path) {
        if (path == null) return 0;
        String p = path.toLowerCase(Locale.ROOT);
        if (p.startsWith("netherite_")) return 8;
        if (p.startsWith("diamond_")) return 7;
        if (p.startsWith("iron_")) return 6;
        if (p.startsWith("chainmail_")) return 5;
        if (p.startsWith("copper_")) return 4;
        if (p.startsWith("golden_")) return 3;
        if (p.startsWith("turtle_")) return 2;
        if (p.startsWith("leather_")) return 1;
        return 0;
    }

    /** Material first, then how much of the durability is left (0..1). Enchantments are not looked at. */
    public static int score(String path, double durabilityLeft) {
        double d = Math.max(0, Math.min(1, durabilityLeft));
        return tier(path) * 100 + (int) Math.round(d * 50);
    }

    /** A candidate must clearly beat what is worn, so two similar pieces are not swapped back and forth. */
    public static boolean better(int candidateScore, int wornScore) {
        return candidateScore > wornScore + 10;
    }

    /** Pieces that are nearly broken are not put on. */
    public static boolean usable(double durabilityLeft) {
        return durabilityLeft >= 0.05;
    }
}
