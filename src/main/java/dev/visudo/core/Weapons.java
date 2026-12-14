package dev.visudo.core;

import java.util.List;

/** Ranks melee weapons by item name. Contains no game classes. */
public final class Weapons {
    private Weapons() {
    }

    private static int tier(String path) {
        if (path.startsWith("netherite_")) return 5;
        if (path.startsWith("diamond_")) return 4;
        if (path.startsWith("iron_")) return 3;
        if (path.startsWith("stone_")) return 2;
        if (path.startsWith("golden_") || path.startsWith("wooden_")) return 1;
        return 0;
    }

    /** 0 for something that is not a weapon; swords beat axes of the same material, any better material beats a worse one. */
    public static int score(String path) {
        if (path == null) return 0;
        if (path.endsWith("_sword")) return 100 + tier(path);
        if (path.endsWith("_axe")) return 50 + tier(path);
        if (path.equals("trident")) return 40;
        return 0;
    }

    /** Index of the best weapon in the list, the first one on a tie, or -1 when there is none. */
    public static int best(List<String> paths) {
        int bestIndex = -1, bestScore = 0;
        for (int i = 0; i < paths.size(); i++) {
            int s = score(paths.get(i));
            if (s > bestScore) {
                bestScore = s;
                bestIndex = i;
            }
        }
        return bestIndex;
    }
}
