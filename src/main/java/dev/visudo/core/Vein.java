package dev.visudo.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Finds the blocks of one connected vein (an ore deposit, a tree trunk). Contains no game classes. */
public final class Vein {
    public interface Matcher {
        boolean at(int x, int y, int z);
    }

    private Vein() {
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    /**
     * The matching blocks that touch the start block, or touch each other in a chain (corners count). The start block
     * itself is not in the result. At most {@code max} blocks, none farther than {@code range} (in every axis) from the
     * start. The nearest ones in the chain come first.
     */
    public static List<int[]> find(int sx, int sy, int sz, Matcher matcher, int max, int range) {
        List<int[]> out = new ArrayList<>();
        if (max <= 0) return out;
        Set<Long> seen = new HashSet<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        seen.add(key(sx, sy, sz));
        queue.add(new int[] {sx, sy, sz});
        while (!queue.isEmpty() && out.size() < max) {
            int[] cur = queue.poll();
            for (int dx = -1; dx <= 1 && out.size() < max; dx++) {
                for (int dy = -1; dy <= 1 && out.size() < max; dy++) {
                    for (int dz = -1; dz <= 1 && out.size() < max; dz++) {
                        if (dx == 0 && dy == 0 && dz == 0) continue;
                        int x = cur[0] + dx, y = cur[1] + dy, z = cur[2] + dz;
                        if (Math.abs(x - sx) > range || Math.abs(y - sy) > range || Math.abs(z - sz) > range) continue;
                        if (!seen.add(key(x, y, z))) continue;
                        if (!matcher.at(x, y, z)) continue;
                        int[] n = {x, y, z};
                        out.add(n);
                        queue.add(n);
                    }
                }
            }
        }
        return out;
    }
}
