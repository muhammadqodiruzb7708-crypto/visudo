package dev.visudo.core;

import java.util.ArrayList;
import java.util.List;

/** Where to put a block and what to click on to put it there. Contains no game classes. */
public final class Placement {
    /** Direction offsets: down, up, north (-z), south (+z), west (-x), east (+x). */
    public static final int[][] DIRS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    /** A cell that can be clicked on: a real block, not air, not something a placed block would replace. */
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    private Placement() {
    }

    /**
     * Which neighbour of the target cell to click on: the index into {@link #DIRS} of the neighbour that holds a
     * block (the block is placed on the face turned towards the target), preferring the one below, then the sides, then
     * the one above. -1 when the target floats in the air with nothing next to it.
     */
    public static int support(Solid solid, int x, int y, int z) {
        int[] order = {0, 2, 3, 4, 5, 1};
        for (int d : order) {
            if (solid.at(x + DIRS[d][0], y + DIRS[d][1], z + DIRS[d][2])) return d;
        }
        return -1;
    }

    /** The cell under the feet and, when moving, the cell under the feet a moment later (nearest first). */
    public static List<int[]> below(double px, double py, double pz, double vx, double vz, double ahead) {
        List<int[]> out = new ArrayList<>();
        int bx = (int) Math.floor(px), by = (int) Math.floor(py) - 1, bz = (int) Math.floor(pz);
        out.add(new int[] {bx, by, bz});
        int nx = (int) Math.floor(px + vx * ahead), nz = (int) Math.floor(pz + vz * ahead);
        if (nx != bx || nz != bz) out.add(new int[] {nx, by, nz});
        return out;
    }

    /** The four cells next to the feet on the same level: east, west, south, north. */
    public static List<int[]> ring(int x, int y, int z) {
        return List.of(new int[] {x + 1, y, z}, new int[] {x - 1, y, z}, new int[] {x, y, z + 1}, new int[] {x, y, z - 1});
    }
}
