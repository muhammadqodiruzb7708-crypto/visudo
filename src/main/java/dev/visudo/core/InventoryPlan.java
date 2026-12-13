package dev.visudo.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Works out the clicks that tidy a row of inventory slots: unfinished stacks of the same item are merged, then the
 * items are put in order by key (biggest stacks first where it costs nothing), empty slots last. Every step is a plain
 * left-click sequence the game accepts: a merge never touches a full stack, and a swap never exchanges two stacks of the
 * same item (the game would merge them instead of swapping). Contains no game classes.
 */
public final class InventoryPlan {
    /** One step. A merge moves as much as fits from {@code from} onto {@code to}; a swap exchanges two slots. */
    public record Op(boolean merge, int from, int to) {
    }

    private InventoryPlan() {
    }

    /**
     * @param keys   item key per slot (equal keys mean the stacks can merge), null for an empty slot
     * @param counts stack size per slot
     * @param max    largest stack size per slot
     */
    public static List<Op> plan(String[] keys, int[] counts, int[] max) {
        int n = keys.length;
        String[] k = Arrays.copyOf(keys, n);
        int[] c = Arrays.copyOf(counts, n);
        List<Op> ops = new ArrayList<>();
        // merge: only unfinished stacks are combined, so a tidy inventory yields nothing
        for (int i = 0; i < n; i++) {
            if (k[i] == null || c[i] >= max[i]) continue;
            for (int j = i + 1; j < n && c[i] < max[i]; j++) {
                if (k[j] == null || !k[j].equals(k[i]) || c[j] >= max[j] || c[j] <= 0) continue;
                int t = Math.min(max[i] - c[i], c[j]);
                ops.add(new Op(true, j, i));
                c[i] += t;
                c[j] -= t;
                if (c[j] == 0) k[j] = null;
            }
        }
        // order: position p gets the smallest key still left; if p already holds it, nothing moves
        for (int p = 0; p < n; p++) {
            String least = null;
            for (int s = p; s < n; s++) if (k[s] != null && (least == null || k[s].compareTo(least) < 0)) least = k[s];
            if (least == null) break;
            if (least.equals(k[p])) continue;
            int q = -1;
            for (int s = p + 1; s < n; s++) {
                if (k[s] == null || !k[s].equals(least)) continue;
                if (q < 0 || c[s] > c[q]) q = s;
            }
            ops.add(new Op(false, p, q));
            String sk = k[p];
            k[p] = k[q];
            k[q] = sk;
            int sc = c[p];
            c[p] = c[q];
            c[q] = sc;
        }
        return ops;
    }
}
