package dev.visudo.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Finds a walking route over a block grid with A*. A cell (x, y, z) is where the player's feet are (on a slab: the cell
 * above the slab); the player is two cells tall. Moves: a step to one of the four neighbours on the same level, a step
 * up (needs room to jump), a drop, and a diagonal step on the same level when both corners are free. Water, lava, fire
 * and the like are never entered. Contains no game classes.
 */
public final class Pathfinder {
    /** The world as the pathfinder sees it. Cells outside the loaded world should report {@code solid}. */
    public interface Terrain {
        /** True when the cell blocks the body (a block with collision). */
        boolean solid(int x, int y, int z);

        /** True when the cell must never be entered: lava, water, fire, cactus... */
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
    }

    public record Node(int x, int y, int z) {
    }

    /** {@code path} starts with the start cell. {@code complete} is false when it only gets as close as it could. */
    public record Result(List<Node> path, boolean complete, int visited) {
    }

    /** {@code maxDrop}: the highest fall in blocks. {@code jump}: whether steps that need a jump are allowed. */
    public record Options(int maxDrop, boolean jump) {
    }

    public static final int MAX_DROP = 3;
    public static final Options DEFAULT = new Options(MAX_DROP, true);

    private Pathfinder() {
    }

    private static boolean free(Terrain t, int x, int y, int z) {
        return !t.solid(x, y, z) && !t.avoid(x, y, z);
    }

    /** Can the player stand here: body room, safe, and a floor below. */
    public static boolean standable(Terrain t, int x, int y, int z) {
        return free(t, x, y, z) && free(t, x, y + 1, z) && !t.wet(x, y + 1, z) && t.floor(x, y - 1, z);
    }

    private static boolean clean(Terrain t, int x, int y, int z) {
        return free(t, x, y, z) && !t.diggable(x, y, z);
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

    /** Whether one step between two neighbouring cells is allowed. For tests and for checking a route. */
    public static boolean legalMove(Terrain t, Node a, Node b) {
        return legalMove(t, a, b, DEFAULT);
    }

    public static boolean legalMove(Terrain t, Node a, Node b, Options opt) {
        int dx = b.x() - a.x(), dz = b.z() - a.z(), dy = b.y() - a.y();
        if (Math.abs(dx) > 1 || Math.abs(dz) > 1 || (dx == 0 && dz == 0)) return false;
        if (!standable(t, b.x(), b.y(), b.z())) return false;
        if (surface(t, b) - surface(t, a) > (opt.jump() ? 1.25 : 0.6)) return false; // too high to get onto
        boolean diagonal = dx != 0 && dz != 0;
        if (diagonal) {
            if (dy != 0) return false;
            return clean(t, a.x() + dx, a.y(), a.z()) && clean(t, a.x() + dx, a.y() + 1, a.z())
                && clean(t, a.x(), a.y(), a.z() + dz) && clean(t, a.x(), a.y() + 1, a.z() + dz);
        }
        if (dy == 0) return true;
        if (dy == 1) return free(t, a.x(), a.y() + 2, a.z()); // head room to jump
        if (dy < 0 && dy >= -opt.maxDrop()) {
            for (int y = a.y(); y > b.y(); y--) { // the shaft down must be open
                if (!free(t, b.x(), y, b.z()) || !free(t, b.x(), y + 1, b.z())) return false;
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
        final int id;
        State parent;
        double g;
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
            this.t = t;
            this.goalX = goalX;
            this.goalY = goalY;
            this.goalZ = goalZ;
            this.maxNodes = maxNodes;
            this.opt = opt;
            this.anyY = goalY == Integer.MIN_VALUE;
            State s0 = new State(start, 0);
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

        /** The route, once {@link #step} has returned true. */
        public Result result() {
            return result;
        }

        private void expand(State cur) {
            Node n = cur.node;
            if (n.x() == goalX && n.z() == goalZ && (anyY || n.y() == goalY)) {
                result = new Result(build(cur), true, visited);
                return;
            }
            double h = heuristic(n, goalX, goalY, goalZ, anyY);
            if (h < bestH) {
                bestH = h;
                best = cur;
            }
            for (int[] d : DIRS) {
                int nx = n.x() + d[0], nz = n.z() + d[1];
                boolean diagonal = d[0] != 0 && d[1] != 0;
                for (int dy = 1; dy >= -opt.maxDrop(); dy--) {
                    if (diagonal && dy != 0) continue;
                    Node m = new Node(nx, n.y() + dy, nz);
                    if (!legalMove(t, n, m, opt)) continue;
                    double cost = (diagonal ? Math.sqrt(2) : 1) + (dy > 0 ? 0.6 : dy < 0 ? 0.3 * -dy : 0) + t.penalty(m.x(), m.y(), m.z()) + stepExtra(t, n, m);
                    long k = key(m.x(), m.y(), m.z());
                    State st = states.get(k);
                    if (st == null) {
                        st = new State(m, byId.size());
                        st.g = Double.MAX_VALUE;
                        states.put(k, st);
                        byId.add(st);
                    }
                    if (st.closed || cur.g + cost >= st.g) continue;
                    st.g = cur.g + cost;
                    st.parent = cur;
                    open.add(new double[] {st.g + heuristic(m, goalX, goalY, goalZ, anyY), st.id});
                    break; // for a given direction only one level is standable (the first that works)
                }
            }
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

