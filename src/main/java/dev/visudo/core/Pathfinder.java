package dev.visudo.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Finds a walking route over a block grid with A*. A cell (x, y, z) is where the player's feet are; the player is two
 * cells tall. Moves: a step to one of the four neighbours on the same level, a step up by one block (needs room to
 * jump), a drop of up to three blocks, and a diagonal step on the same level when both corners are free. Water, lava,
 * fire and the like are never entered. Contains no game classes.
 *
 * <p>{@link #find} runs a whole search at once. {@link Search} is the same search that can be run a few milliseconds
 * at a time (one slice per game tick), so a long search never freezes a frame.
 */
public final class Pathfinder {
    /** The world as the pathfinder sees it. Cells outside the loaded world should report {@code solid}. */
    public interface Terrain {
        /** True when the cell blocks the body (a block with collision). */
        boolean solid(int x, int y, int z);

        /** True when the cell must not be entered at feet level or head level: lava, water, fire, cactus... */
        boolean avoid(int x, int y, int z);

        /** True when a block can be stood on: a full solid block that is safe to touch. */
        default boolean floor(int x, int y, int z) {
            return solid(x, y, z) && !avoid(x, y, z);
        }
    }

    public record Node(int x, int y, int z) {
    }

    /** {@code path} starts with the start cell. {@code complete} is false when it only gets as close as it could. */
    public record Result(List<Node> path, boolean complete, int visited) {
    }

    public static final int MAX_DROP = 3;

    private static final int[][] DIRS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
    private static final double DIAGONAL = Math.sqrt(2);

    private Pathfinder() {
    }

    private static boolean free(Terrain t, int x, int y, int z) {
        return !t.solid(x, y, z) && !t.avoid(x, y, z);
    }

    /** Can the player stand here: body room, safe, and a floor below. */
    public static boolean standable(Terrain t, int x, int y, int z) {
        return free(t, x, y, z) && free(t, x, y + 1, z) && t.floor(x, y - 1, z);
    }

    /** Whether one step between two neighbouring cells is allowed. For tests and for checking a route. */
    public static boolean legalMove(Terrain t, Node a, Node b) {
        return legal(t, a.x(), a.y(), a.z(), b.x(), b.y(), b.z());
    }

    /** The same check on plain numbers, so the search does not create a Node for every move it only tries. */
    private static boolean legal(Terrain t, int ax, int ay, int az, int bx, int by, int bz) {
        int dx = bx - ax, dz = bz - az, dy = by - ay;
        if (Math.abs(dx) > 1 || Math.abs(dz) > 1 || (dx == 0 && dz == 0)) return false;
        if (!standable(t, bx, by, bz)) return false;
        boolean diagonal = dx != 0 && dz != 0;
        if (diagonal) {
            if (dy != 0) return false;
            return free(t, ax + dx, ay, az) && free(t, ax + dx, ay + 1, az)
                && free(t, ax, ay, az + dz) && free(t, ax, ay + 1, az + dz);
        }
        if (dy == 0) return true;
        if (dy == 1) return free(t, ax, ay + 2, az); // head room to jump
        if (dy < 0 && dy >= -MAX_DROP) {
            for (int y = ay; y > by; y--) { // the shaft down must be open
                if (!free(t, bx, y, bz) || !free(t, bx, y + 1, bz)) return false;
            }
            return true;
        }
        return false;
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | ((y + 2048) & 0xFFF);
    }

    private static final class State {
        final Node node;
        State parent;
        double g = Double.MAX_VALUE;
        boolean closed;

        State(Node node) {
            this.node = node;
        }
    }

    /** One waiting entry of the open list; a state may be in the list several times with different costs. */
    private record Open(double f, State state) {
    }

    /** A map from a packed cell to its state, on plain arrays: no boxing of keys, no entry objects. */
    private static final class StateMap {
        private long[] keys = new long[1024];
        private State[] vals = new State[1024];
        private int size;

        private static int slot(long k, int mask) {
            long h = k * 0x9E3779B97F4A7C15L;
            return (int) (h >>> 40) & mask;
        }

        State get(long k) {
            int mask = keys.length - 1;
            for (int i = slot(k, mask); vals[i] != null; i = (i + 1) & mask) {
                if (keys[i] == k) return vals[i];
            }
            return null;
        }

        /** Adds a key that is not in the map yet. */
        void put(long k, State v) {
            if ((size + 1) * 2 > keys.length) grow();
            insert(keys, vals, k, v);
            size++;
        }

        private static void insert(long[] ks, State[] vs, long k, State v) {
            int mask = ks.length - 1;
            int i = slot(k, mask);
            while (vs[i] != null) i = (i + 1) & mask;
            ks[i] = k;
            vs[i] = v;
        }

        private void grow() {
            long[] nk = new long[keys.length * 2];
            State[] nv = new State[vals.length * 2];
            for (int i = 0; i < keys.length; i++) {
                if (vals[i] != null) insert(nk, nv, keys[i], vals[i]);
            }
            keys = nk;
            vals = nv;
        }
    }

    private static double heuristic(Node n, int gx, int gy, int gz, boolean anyY) {
        double dx = Math.abs(n.x() - gx), dz = Math.abs(n.z() - gz);
        double h = Math.max(dx, dz) + (DIAGONAL - 1) * Math.min(dx, dz);
        if (!anyY) h += Math.abs(n.y() - gy) * 0.5;
        return h;
    }

    /**
     * A search that can be paused. Call {@link #advance} again and again (for example once per game tick with a budget
     * of a few milliseconds) until it returns true, then read {@link #result()}.
     */
    public static final class Search {
        private final Terrain t;
        private final int goalX, goalY, goalZ, maxNodes;
        private final boolean anyY;
        private final StateMap states = new StateMap();
        private final PriorityQueue<Open> open = new PriorityQueue<>((a, b) -> Double.compare(a.f(), b.f()));
        private State best;
        private double bestH;
        private int visited;
        private Result result;

        /**
         * @param goalY the goal level, or {@link Integer#MIN_VALUE} to accept any level at (goalX, goalZ)
         * @param maxNodes how many cells may be looked at before giving up (bounds the work)
         */
        public Search(Terrain t, Node start, int goalX, int goalY, int goalZ, int maxNodes) {
            this.t = t;
            this.goalX = goalX;
            this.goalY = goalY;
            this.goalZ = goalZ;
            this.maxNodes = maxNodes;
            this.anyY = goalY == Integer.MIN_VALUE;
            State s0 = new State(start);
            s0.g = 0;
            states.put(key(start.x(), start.y(), start.z()), s0);
            bestH = heuristic(start, goalX, goalY, goalZ, anyY);
            open.add(new Open(bestH, s0));
            best = s0;
        }

        /** True when the search has finished (a route, or the closest approach, is ready in {@link #result()}). */
        public boolean done() {
            return result != null;
        }

        public int visited() {
            return visited;
        }

        /** The finished result; before the search is done, the closest approach found so far. */
        public Result result() {
            return result != null ? result : new Result(build(best), false, visited);
        }

        /**
         * Works for about {@code budgetNanos} nanoseconds (at least a few dozen cells), then pauses.
         * Pass {@link Long#MAX_VALUE} to run to the end. Returns true when the search is finished.
         */
        public boolean advance(long budgetNanos) {
            if (result != null) return true;
            long deadline = budgetNanos == Long.MAX_VALUE ? 0 : System.nanoTime() + budgetNanos;
            int sinceClock = 0;
            while (!open.isEmpty() && visited < maxNodes) {
                if (deadline != 0 && (++sinceClock & 31) == 0 && System.nanoTime() >= deadline) return false;
                State cur = open.poll().state();
                if (cur.closed) continue;
                cur.closed = true;
                visited++;
                Node n = cur.node;
                if (n.x() == goalX && n.z() == goalZ && (anyY || n.y() == goalY)) {
                    result = new Result(build(cur), true, visited);
                    return true;
                }
                double h = heuristic(n, goalX, goalY, goalZ, anyY);
                if (h < bestH) {
                    bestH = h;
                    best = cur;
                }
                expand(cur);
            }
            result = new Result(build(best), false, visited);
            return true;
        }

        private void expand(State cur) {
            Node n = cur.node;
            for (int[] d : DIRS) {
                int nx = n.x() + d[0], nz = n.z() + d[1];
                boolean diagonal = d[0] != 0 && d[1] != 0;
                for (int dy = 1; dy >= -MAX_DROP; dy--) {
                    if (diagonal && dy != 0) continue;
                    int ny = n.y() + dy;
                    if (!legal(t, n.x(), n.y(), n.z(), nx, ny, nz)) continue;
                    double cost = (diagonal ? DIAGONAL : 1) + (dy > 0 ? 0.6 : dy < 0 ? 0.3 * -dy : 0);
                    long k = key(nx, ny, nz);
                    State st = states.get(k);
                    if (st == null) {
                        st = new State(new Node(nx, ny, nz));
                        states.put(k, st);
                    }
                    if (st.closed || cur.g + cost >= st.g) continue;
                    st.g = cur.g + cost;
                    st.parent = cur;
                    open.add(new Open(st.g + heuristic(st.node, goalX, goalY, goalZ, anyY), st));
                    break; // for a given direction only one level is standable (the first that works)
                }
            }
        }
    }

    /**
     * Runs a whole search at once.
     *
     * @param goalY the goal level, or {@link Integer#MIN_VALUE} to accept any level at (goalX, goalZ)
     * @param maxNodes how many cells may be looked at before giving up (bounds the time spent)
     */
    public static Result find(Terrain t, Node start, int goalX, int goalY, int goalZ, int maxNodes) {
        Search s = new Search(t, start, goalX, goalY, goalZ, maxNodes);
        s.advance(Long.MAX_VALUE);
        return s.result();
    }

    private static List<Node> build(State end) {
        List<Node> path = new ArrayList<>();
        for (State s = end; s != null; s = s.parent) path.add(s.node);
        Collections.reverse(path);
        return path;
    }
}
