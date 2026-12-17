package dev.visudo.army;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Standing places for a group around a point, so ten units sent to one block do not all push for the same spot. */
public final class Formation {
    private Formation() {
    }

    /** {@code n} spots (x,z) in rings around the centre; the first is the centre itself. */
    public static List<double[]> spread(double cx, double cz, int n, double spacing) {
        List<double[]> out = new ArrayList<>();
        if (n <= 0) return out;
        out.add(new double[] {cx, cz});
        int ring = 1;
        while (out.size() < n) {
            int count = 6 * ring;
            double shift = ring % 2 == 0 ? Math.PI / count : 0;
            for (int i = 0; i < count && out.size() < n; i++) {
                double a = 2 * Math.PI * i / count + shift;
                out.add(new double[] {cx + Math.cos(a) * ring * spacing, cz + Math.sin(a) * ring * spacing});
            }
            ring++;
        }
        return out;
    }

    /** For each unit position (x,z) the index of the slot it should take; nearest pairs first, every slot used once. */
    public static int[] assign(double[][] units, List<double[]> slots) {
        int n = units.length, m = slots.size();
        int[] out = new int[n];
        Arrays.fill(out, -1);
        record Pair(int u, int s, double d) {
        }
        List<Pair> pairs = new ArrayList<>(n * m);
        for (int u = 0; u < n; u++) {
            for (int s = 0; s < m; s++) {
                double dx = units[u][0] - slots.get(s)[0], dz = units[u][1] - slots.get(s)[1];
                pairs.add(new Pair(u, s, dx * dx + dz * dz));
            }
        }
        pairs.sort((a, b) -> Double.compare(a.d(), b.d()));
        boolean[] slotUsed = new boolean[m];
        int placed = 0;
        for (Pair p : pairs) {
            if (out[p.u()] >= 0 || slotUsed[p.s()]) continue;
            out[p.u()] = p.s();
            slotUsed[p.s()] = true;
            if (++placed == Math.min(n, m)) break;
        }
        return out;
    }
}
