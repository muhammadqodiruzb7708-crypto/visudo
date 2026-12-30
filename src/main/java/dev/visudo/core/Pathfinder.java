package dev.visudo.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Finds a walking route over a block grid with A*. A cell (x, y, z) is where the player's feet are (on a slab: the cell
 * above the slab); the player is two cells tall. Moves: to a neighbour on the same level, one up or a drop (straight or
 * diagonal), a jump over a one block gap, up and down ladders and vines, along the surface of water, a high drop into
 * water, and through doors. Lava, fire and the like are never entered. Contains no game classes.
 */
public final class Pathfinder {
    /** The world as the pathfinder sees it. Cells outside the loaded world should report {@code solid}. */
    public interface Terrain {
        /** True when the cell blocks the body (a block with collision). */
        boolean solid(int x, int y, int z);

        /** True when the cell must never be entered: lava, fire, cactus... */
        boolean avoid(int x, int y, int z);

        /** True when the block in this cell can be stood on. */
        default boolean floor(int x, int y, int z) {
            return solid(x, y, z) && !avoid(x, y, z);
        }

        /** How high the top of a floor block is inside its cell: 1 for a full block, 0.5 for a bottom slab. */
        default double top(int x, int y, int z) {
            return 1;
        }

        /** Extra cost (never negative) of standing here, for example next to lava or an edge. */
        default double penalty(int x, int y, int z) {
            return 0;
        }

        /** True when the cell holds water: it can be waded through (feet in water, head in air) but costs more. */
        default boolean wet(int x, int y, int z) {
            return false;
        }

        /** Extra cost of having this cell as part of the body space (water, or a block that has to be dug out). */
        default double extra(int x, int y, int z) {
            return 0;
        }

        /** True when the cell only counts as open because it can be dug out; a diagonal step must not cut such a corner. */
        default boolean diggable(int x, int y, int z) {
            return false;
        }

        /** Water that can be swum in. */
        default boolean water(int x, int y, int z) {
            return false;
        }

        /** A ladder or vine: it holds the player without a floor. */
        default boolean climbable(int x, int y, int z) {
            return false;
        }

        /** For a door or gate that opens by hand: 0 when it is passed along x, 1 along z. Otherwise -1. */
        default int doorAxis(int x, int y, int z) {
            return -1;
        }
    }

    public record Node(int x, int y, int z) {
    }

    /** {@code path} starts with the start cell. {@code complete} is false when it only gets as close as it could. */
    public record Result(List<Node> path, boolean complete, int visited) {
    }

    /** {@code maxDrop}: the highest fall onto ground. {@code jump}: jumps allowed. {@code swim}: water allowed. */
    public record Options(int maxDrop, boolean jump, boolean swim, boolean gaps) {
        /** {@code gaps}: bir blokli jar ustidan sakrash mumkinmi (pastda lava bo'lsa, xavfli). */
        public Options(int maxDrop, boolean jump, boolean swim) {
            this(maxDrop, jump, swim, jump);
        }

        public Options(int maxDrop, boolean jump) {
            this(maxDrop, jump, true);
        }
    }

    public static final int MAX_DROP = 3;
    public static final int MAX_WATER_DROP = 20;
    public static final Options DEFAULT = new Options(MAX_DROP, true, true);

    private Pathfinder() {
    }

    private static boolean free(Terrain t, int x, int y, int z, Options o) {
        return !t.solid(x, y, z) && !t.avoid(x, y, z) && (o.swim() || !t.water(x, y, z));
    }

    /** Can the player be here: body room, safe, head above water, and something holds them up. */
    public static boolean standable(Terrain t, int x, int y, int z) {
        return standable(t, x, y, z, DEFAULT);
    }

    private static boolean standable(Terrain t, int x, int y, int z, Options o) {
        return free(t, x, y, z, o) && free(t, x, y + 1, z, o) && !t.water(x, y + 1, z) && !t.wet(x, y + 1, z)
            && (t.floor(x, y - 1, z) || t.climbable(x, y, z) || t.water(x, y, z));
    }

    private static boolean clean(Terrain t, int x, int y, int z, Options o) {
        return free(t, x, y, z, o) && !t.diggable(x, y, z);
    }

    /** Extra cost of the cells a step passes through (wading, digging). */
    private static double stepExtra(Terrain t, Node a, Node b) {
        double e = 0;
        if (b.y() < a.y()) {
            for (int y = b.y(); y <= a.y() + 1; y++) e += t.extra(b.x(), y, b.z());
        } else {
            e += t.extra(b.x(), b.y(), b.z()) + t.extra(b.x(), b.y() + 1, b.z());
            if (b.y() > a.y()) e += t.extra(a.x(), a.y() + 2, a.z());
        }
        return e;
    }

    private static double surface(Terrain t, Node n) {
        return n.y() - 1 + t.top(n.x(), n.y() - 1, n.z());
    }

    private static boolean door(Terrain t, int x, int y, int z) {
        return t.doorAxis(x, y, z) >= 0;
    }

    /** Whether one move between two cells is allowed. For tests and for checking a route. */
    public static boolean legalMove(Terrain t, Node a, Node b) {
        return legalMove(t, a, b, DEFAULT);
    }

    public static boolean legalMove(Terrain t, Node a, Node b, Options o) {
        int dx = b.x() - a.x(), dz = b.z() - a.z(), dy = b.y() - a.y();
        if (!standable(t, b.x(), b.y(), b.z(), o)) return false;
        if (dx == 0 && dz == 0) { // ladders and vines
            if (dy == 1) return t.climbable(a.x(), a.y(), a.z()) && t.climbable(b.x(), b.y(), b.z());
            return dy == -1 && t.climbable(b.x(), b.y(), b.z());
        }
        if (Math.abs(dx) + Math.abs(dz) == 2 && (dx == 0 || dz == 0)) return gap(t, a, b, o);
        if (Math.abs(dx) > 1 || Math.abs(dz) > 1) return false;
        if (surface(t, b) - surface(t, a) > (o.jump() ? 1.25 : 0.6)) return false; // too high to get onto
        boolean diagonal = dx != 0 && dz != 0;
        int axisA = t.doorAxis(a.x(), a.y(), a.z()), axisB = t.doorAxis(b.x(), b.y(), b.z());
        if (axisA >= 0 || axisB >= 0) {
            int axis = dx != 0 ? 0 : 1;
            if (diagonal || (axisA >= 0 && axisA != axis) || (axisB >= 0 && axisB != axis)) return false;
        }
        if (dy > 1) return false;
        if (dy < 0) {
            int limit = o.swim() && t.water(b.x(), b.y(), b.z()) ? MAX_WATER_DROP : o.maxDrop();
            if (-dy > limit) return false;
            for (int y = a.y(); y > b.y(); y--) { // the shaft down must be open
                if (!free(t, b.x(), y, b.z(), o) || !free(t, b.x(), y + 1, b.z(), o)) return false;
            }
        }
        if (diagonal && dy != 0 && o.jump() && !o.gaps()) return false; // jar ustida qiyshiq sakrash xavfli
        if (diagonal) {
            if (t.climbable(a.x(), a.y(), a.z()) || t.climbable(b.x(), b.y(), b.z())) return false;
            for (int y = Math.min(a.y(), b.y()); y <= Math.max(a.y(), b.y()) + 1; y++) { // both corners open
                if (!clean(t, a.x() + dx, y, a.z(), o) || !clean(t, a.x(), y, a.z() + dz, o)) return false;
                if (door(t, a.x() + dx, y, a.z()) || door(t, a.x(), y, a.z() + dz)) return false;
            }
        }
        return dy != 1 || free(t, a.x(), a.y() + 2, a.z(), o); // head room to jump
    }

    /** A jump over one missing floor block, only where going a little too far is harmless. */
    private static boolean gap(Terrain t, Node a, Node b, Options o) {
        if (!o.gaps() || a.y() != b.y()) return false;
        int sx = (b.x() - a.x()) / 2, sz = (b.z() - a.z()) / 2, mx = a.x() + sx, mz = a.z() + sz, y = a.y();
        if (!t.floor(a.x(), y - 1, a.z()) || !t.floor(b.x(), y - 1, b.z()) || t.floor(mx, y - 1, mz)) return false;
        for (int k = 1; k <= 3; k++) if (t.avoid(mx, y - k, mz)) return false; // never over lava or fire
        for (int h = 0; h <= 2; h++) if (!free(t, mx, y + h, mz, o) || door(t, mx, y + h, mz)) return false;
        if (!free(t, a.x(), y + 2, a.z(), o) || !free(t, b.x(), y + 2, b.z(), o)) return false;
        if (door(t, a.x(), y, a.z()) || door(t, b.x(), y, b.z())) return false;
        return t.floor(b.x() + sx, y - 1, b.z() + sz) || t.solid(b.x() + sx, y, b.z() + sz);
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | ((y + 2048) & 0xFFF);
    }

    private static final class State {
        final Node node;
        final int id;
        State parent;
        double g = Double.MAX_VALUE;
        boolean closed;

        State(Node node, int id) {
            this.node = node;
            this.id = id;
        }
    }

    private static double heuristic(Node n, int gx, int gy, int gz, boolean anyY) {
        double dx = Math.abs(n.x() - gx), dz = Math.abs(n.z() - gz);
        double h = Math.max(dx, dz) + (Math.sqrt(2) - 1) * Math.min(dx, dz);
        // never more than the real cost: a step up costs at least 0.5 extra, a drop 0.3 per block
        if (!anyY) h += n.y() < gy ? (gy - n.y()) * 0.5 : (n.y() - gy) * 0.3;
        return h;
    }

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** A search that can be done a few cells at a time, so that it never freezes the game. */
    public static final class Search {
        private final Terrain t;
        private final int goalX, goalY, goalZ, maxNodes;
        private final boolean anyY;
        private final Options opt;
        private final double weight;
        private final int near;
        private final Map<Long, State> states = new HashMap<>();
        private final PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0])); // {f, id}
        private final List<State> byId = new ArrayList<>();
        private State best;
        private double bestH;
        private int visited;
        private Result result;

        /**
         * @param goalY the goal level, or {@link Integer#MIN_VALUE} to accept any level at (goalX, goalZ)
         * @param maxNodes how many cells may be looked at before giving up
         */
        public Search(Terrain t, Node start, int goalX, int goalY, int goalZ, int maxNodes, Options opt) {
            this(t, start, goalX, goalY, goalZ, maxNodes, opt, 1, 0);
        }

        /**
         * {@code weight} above 1 hurries towards the goal: far fewer cells are looked at where every step is dear (digging), and the
         * route may cost up to that many times the best one. {@code near}: getting this close to the goal (in every direction) is enough.
         */
        public Search(Terrain t, Node start, int goalX, int goalY, int goalZ, int maxNodes, Options opt, double weight, int near) {
            this.weight = weight;
            this.near = near;
            this.t = t;
            this.goalX = goalX;
            this.goalY = goalY;
            this.goalZ = goalZ;
            this.maxNodes = maxNodes;
            this.opt = opt;
            this.anyY = goalY == Integer.MIN_VALUE;
            State s0 = new State(start, 0);
            s0.g = 0;
            states.put(key(start.x(), start.y(), start.z()), s0);
            byId.add(s0);
            best = s0;
            bestH = heuristic(start, goalX, goalY, goalZ, anyY);
            open.add(new double[] {bestH, 0});
        }

        /** Looks at up to {@code nodes} more cells. True when the search is over. */
        public boolean step(int nodes) {
            int done = 0;
            while (result == null && done < nodes) {
                if (open.isEmpty() || visited >= maxNodes) {
                    result = new Result(build(best), false, visited);
                    break;
                }
                State cur = byId.get((int) open.poll()[1]);
                if (cur.closed) continue;
                cur.closed = true;
                visited++;
                done++;
                expand(cur);
            }
            return result != null;
        }

        public int visited() {
            return visited;
        }

        /** The route, once {@link #step} has returned true. */
        public Result result() {
            return result;
        }

        private void expand(State cur) {
            Node n = cur.node;
            if (Math.abs(n.x() - goalX) <= near && Math.abs(n.z() - goalZ) <= near && (anyY || Math.abs(n.y() - goalY) <= near)) {
                result = new Result(build(cur), true, visited);
                return;
            }
            double h = heuristic(n, goalX, goalY, goalZ, anyY);
            if (h < bestH) {
                bestH = h;
                best = cur;
            }
            for (int i = 0; i < DIRS.length; i++) {
                int nx = n.x() + DIRS[i][0], nz = n.z() + DIRS[i][1];
                for (int dy = 1; dy >= -opt.maxDrop(); dy--) consider(cur, nx, n.y() + dy, nz);
                if (i >= 4) continue;
                if (opt.swim()) { // further down, only water may catch the fall
                    for (int y = n.y() - opt.maxDrop() - 1; y >= n.y() - MAX_WATER_DROP; y--) {
                        if (t.solid(nx, y, nz)) break;
                        if (t.water(nx, y, nz)) {
                            consider(cur, nx, y, nz);
                            break;
                        }
                    }
                }
                consider(cur, n.x() + 2 * DIRS[i][0], n.y(), n.z() + 2 * DIRS[i][1]);
            }
            consider(cur, n.x(), n.y() + 1, n.z());
            consider(cur, n.x(), n.y() - 1, n.z());
        }

        private void consider(State cur, int x, int y, int z) {
            Node n = cur.node, m = new Node(x, y, z);
            if (!legalMove(t, n, m, opt)) return;
            int dx = Math.abs(x - n.x()), dz = Math.abs(z - n.z()), dy = y - n.y();
            double cost;
            if (dx == 0 && dz == 0) cost = dy > 0 ? 1.5 : 1;
            else if (dx == 2 || dz == 2) cost = 3;
            else cost = (dx + dz == 2 ? Math.sqrt(2) : 1) + (dy > 0 ? 0.6 : dy < 0 ? 0.3 * -dy : 0);
            cost += t.penalty(x, y, z) + (dx <= 1 && dz <= 1 ? stepExtra(t, n, m) : t.extra(x, y, z) + t.extra(x, y + 1, z)) + (t.water(x, y, z) ? 1 : 0) + (door(t, x, y, z) ? 1 : 0);
            long k = key(x, y, z);
            State st = states.get(k);
            if (st == null) {
                st = new State(m, byId.size());
                states.put(k, st);
                byId.add(st);
            }
            if (st.closed || cur.g + cost >= st.g) return;
            st.g = cur.g + cost;
            st.parent = cur;
            open.add(new double[] {st.g + weight * heuristic(m, goalX, goalY, goalZ, anyY), st.id});
        }
    }

    public static Result find(Terrain t, Node start, int goalX, int goalY, int goalZ, int maxNodes) {
        return find(t, start, goalX, goalY, goalZ, maxNodes, DEFAULT);
    }

    public static Result find(Terrain t, Node start, int goalX, int goalY, int goalZ, int maxNodes, Options opt) {
        Search s = new Search(t, start, goalX, goalY, goalZ, maxNodes, opt);
        s.step(Integer.MAX_VALUE);
        return s.result();
    }

    private static List<Node> build(State end) {
        List<Node> path = new ArrayList<>();
        for (State s = end; s != null; s = s.parent) path.add(s.node);
        Collections.reverse(path);
        return path;
    }
}

