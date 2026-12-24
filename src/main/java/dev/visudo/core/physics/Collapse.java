package dev.visudo.core.physics;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Bitta blok sindirilsa nimalar qulashini aniq hisoblaydi.
 *
 * <ul>
 *   <li>Og'ir blok (qum, shag'al, sandon, beton kukuni): ostida hech narsa qolmasa tushadi.</li>
 *   <li>Havzacha: masofa ostidagi havzachadan o'zgarmay, yonidagidan +1 bo'lib o'tadi; qattiq blok ustida 0.
 *       Masofa 7 ga yetsa qulaydi.</li>
 * </ul>
 * Tayanch grafining kesish nuqtalari (Tarjan) havzacha masofa qoidasini ko'rmaydi, shuning uchun har nomzod
 * to'g'ridan-to'g'ri simulyatsiya qilinadi.
 */
public final class Collapse {
    public static final byte AIR = 0, SOLID = 1, GRAVITY = 2, SCAFFOLD = 3;
    public static final int MAX_DISTANCE = 7;

    public final int sx, sy, sz;
    private final byte[] cells;
    private final byte[] work;
    private final int[] distance;
    private final ArrayDeque<Integer> queue = new ArrayDeque<>();

    public Collapse(int sx, int sy, int sz) {
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        cells = new byte[sx * sy * sz];
        work = new byte[cells.length];
        distance = new int[cells.length];
    }

    public void set(int x, int y, int z, byte type) {
        cells[index(x, y, z)] = type;
    }

    public byte get(int x, int y, int z) {
        return cells[index(x, y, z)];
    }

    private int index(int x, int y, int z) {
        return (y * sz + z) * sx + x;
    }

    /** (x, y, z) sindirilsa, undan tashqari nechta blok qulaydi. Hudud pastki qatlami mustahkam hisoblanadi. */
    public int falls(int x, int y, int z) {
        System.arraycopy(cells, 0, work, 0, cells.length);
        work[index(x, y, z)] = AIR;
        int layer = sx * sz, total = 0;
        boolean changed = true;
        while (changed) {
            changed = false;
            // Pastdan yuqoriga: ustun bir o'tishda to'liq tushadi.
            for (int i = layer; i < work.length; i++) {
                if (work[i] == GRAVITY && work[i - layer] == AIR) {
                    work[i] = AIR;
                    total++;
                    changed = true;
                }
            }
            int scaffolds = scaffoldFalls();
            total += scaffolds;
            changed |= scaffolds > 0;
        }
        return total;
    }

    private int scaffoldFalls() {
        int layer = sx * sz;
        Arrays.fill(distance, MAX_DISTANCE);
        queue.clear();
        for (int i = 0; i < work.length; i++) {
            if (work[i] != SCAFFOLD) continue;
            int x = i % sx, z = i / sx % sz;
            boolean onSolid = i < layer || work[i - layer] == SOLID || work[i - layer] == GRAVITY;
            // Hudud chetidagi havzacha tashqaridan tayanishi mumkin: ehtiyot uchun mustahkam deb olinadi.
            if (onSolid || x == 0 || z == 0 || x == sx - 1 || z == sz - 1) {
                distance[i] = 0;
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % sx, z = i / sx % sz;
            if (i + layer < work.length) relax(i + layer, distance[i]);
            if (x > 0) relax(i - 1, distance[i] + 1);
            if (x < sx - 1) relax(i + 1, distance[i] + 1);
            if (z > 0) relax(i - sx, distance[i] + 1);
            if (z < sz - 1) relax(i + sx, distance[i] + 1);
        }
        int fallen = 0;
        for (int i = 0; i < work.length; i++) {
            if (work[i] == SCAFFOLD && distance[i] >= MAX_DISTANCE) {
                work[i] = AIR;
                fallen++;
            }
        }
        return fallen;
    }

    private void relax(int i, int d) {
        if (work[i] == SCAFFOLD && d < distance[i]) {
            distance[i] = d;
            queue.add(i);
        }
    }
}
