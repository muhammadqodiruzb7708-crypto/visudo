package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.Pathfinder.Node;
import dev.visudo.core.Pathfinder.Options;
import dev.visudo.core.Pathfinder.Result;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import org.junit.Test;

/** Slabs, penalties, options, stepwise search and shortest routes. */
public class PathfinderMoreTest {
    private static final class World implements Pathfinder.Terrain {
        final Set<Node> blocks = new HashSet<>(), slabs = new HashSet<>(), costly = new HashSet<>();

        @Override
        public boolean solid(int x, int y, int z) {
            return y <= -1 || blocks.contains(new Node(x, y, z)) || slabs.contains(new Node(x, y, z));
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return false;
        }

        @Override
        public double top(int x, int y, int z) {
            return slabs.contains(new Node(x, y, z)) ? 0.5 : 1;
        }

        @Override
        public double penalty(int x, int y, int z) {
            return costly.contains(new Node(x, y, z)) ? 5 : 0;
        }
    }

    private static final Node START = new Node(0, 0, 0);

    @Test
    public void slabsAreWalkedOntoWithoutJumping() {
        World w = new World();
        for (int z = -40; z <= 40; z++) w.slabs.add(new Node(5, 0, z));
        assertTrue(Pathfinder.find(w, START, 10, 0, 0, 20000, new Options(3, false)).complete());
    }

    @Test
    public void fullBlocksNeedJumping() {
        World w = new World();
        for (int z = -200; z <= 200; z++) w.blocks.add(new Node(5, 0, z));
        assertFalse(Pathfinder.find(w, START, 10, 0, 0, 3000, new Options(3, false)).complete());
        assertTrue(Pathfinder.find(w, START, 10, 0, 0, 3000).complete());
    }

    @Test
    public void oneAndAHalfBlocksIsTooHigh() {
        World w = new World();
        w.slabs.add(new Node(0, 0, 0));
        w.blocks.add(new Node(1, 0, 0));
        w.blocks.add(new Node(1, 1, 0));
        assertFalse(Pathfinder.legalMove(w, new Node(0, 1, 0), new Node(1, 2, 0)));
    }

    @Test
    public void costlyCellsAreWalkedAround() {
        World w = new World();
        w.costly.add(new Node(5, 0, 0));
        Result r = Pathfinder.find(w, START, 10, 0, 0, 20000);
        assertTrue(r.complete());
        assertFalse(r.path().contains(new Node(5, 0, 0)));
    }

    @Test
    public void maxDropIsRespected() {
        World w = new World();
        for (int y = 0; y < 3; y++) w.blocks.add(new Node(0, y, 0));
        assertFalse(Pathfinder.find(w, new Node(0, 3, 0), 3, 0, 0, 5000, new Options(1, true)).complete());
        assertTrue(Pathfinder.find(w, new Node(0, 3, 0), 3, 0, 0, 5000).complete());
    }

    @Test
    public void stepwiseSearchGivesTheSameRoute() {
        World w = new World();
        for (int z = -3; z <= 3; z++) {
            w.blocks.add(new Node(5, 0, z));
            w.blocks.add(new Node(5, 1, z));
        }
        Pathfinder.Search s = new Pathfinder.Search(w, START, 10, 0, 0, 20000, Pathfinder.DEFAULT);
        int steps = 0;
        while (!s.step(1)) steps++;
        assertTrue(steps > 10);
        assertEquals(Pathfinder.find(w, START, 10, 0, 0, 20000).path(), s.result().path());
    }

    private static double cost(Node a, Node b) {
        int dy = b.y() - a.y();
        boolean diagonal = a.x() != b.x() && a.z() != b.z();
        return (diagonal ? Math.sqrt(2) : 1) + (dy > 0 ? 0.6 : dy < 0 ? 0.3 * -dy : 0);
    }

    /** Plain Dijkstra over all legal moves, to compare with. */
    private static double shortest(World w, Node start, Node goal) {
        Map<Node, Double> best = new HashMap<>();
        PriorityQueue<Map.Entry<Double, Node>> open = new PriorityQueue<>(Map.Entry.comparingByKey());
        best.put(start, 0.0);
        open.add(Map.entry(0.0, start));
        while (!open.isEmpty()) {
            Map.Entry<Double, Node> e = open.poll();
            Node n = e.getValue();
            if (n.equals(goal)) return e.getKey();
            if (e.getKey() > best.get(n)) continue;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -3; dy <= 1; dy++) {
                Node m = new Node(n.x() + dx, n.y() + dy, n.z() + dz);
                if (Math.abs(m.x()) > 15 || Math.abs(m.z()) > 15 || !Pathfinder.legalMove(w, n, m)) continue;
                double g = e.getKey() + cost(n, m);
                if (g < best.getOrDefault(m, Double.MAX_VALUE)) {
                    best.put(m, g);
                    open.add(Map.entry(g, m));
                }
            }
        }
        return -1;
    }

    @Test
    public void routesAreTheShortest() {
        Random rnd = new Random(5);
        for (int round = 0; round < 30; round++) {
            World w = new World();
            for (int x = -15; x <= 15; x++) {
                w.blocks.add(new Node(x, 0, -15));
                w.blocks.add(new Node(x, 1, -15));
            }
            for (int i = 0; i < 80; i++) {
                int x = rnd.nextInt(20) - 10, z = rnd.nextInt(20) - 10, h = 1 + rnd.nextInt(3);
                if (x == 0 && z == 0) continue;
                for (int y = 0; y < h; y++) w.blocks.add(new Node(x, y, z));
            }
            Node goal = new Node(12, 0, 12);
            Result r = Pathfinder.find(w, START, 12, 0, 12, 100000);
            if (!r.complete()) continue;
            boolean inside = r.path().stream().allMatch(n -> Math.abs(n.x()) <= 15 && Math.abs(n.z()) <= 15);
            if (!inside) continue;
            double total = 0;
            for (int i = 1; i < r.path().size(); i++) total += cost(r.path().get(i - 1), r.path().get(i));
            assertEquals("round " + round, shortest(w, START, goal), total, 1e-6);
        }
    }

    /** Bir blokli jar: tubi yo'q. */
    private static final class Pit implements Pathfinder.Terrain {
        @Override
        public boolean solid(int x, int y, int z) {
            return y <= -1 && x != 5;
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return false;
        }
    }

    @Test
    public void gapsAreJumpedOnlyWhenAllowed() {
        assertTrue(Pathfinder.find(new Pit(), START, 10, 0, 0, 5000, new Options(1, true, true)).complete());
        assertFalse(Pathfinder.find(new Pit(), START, 10, 0, 0, 5000, new Options(1, true, true, false)).complete());
    }

    @Test
    public void withoutGapsStepsUpAreNeverDiagonal() {
        World w = new World();
        w.blocks.add(new Node(1, 0, 1));
        assertTrue(Pathfinder.legalMove(w, START, new Node(1, 1, 1)));
        assertFalse(Pathfinder.legalMove(w, START, new Node(1, 1, 1), new Options(1, true, true, false)));
    }

    @Test
    public void nearIsEnoughAndWeightLooksAtFewerCells() {
        World w = new World();
        for (int x = 3; x <= 30; x++) for (int z = -30; z <= 30; z++) if ((x * 7 + z * 13) % 5 == 0) w.costly.add(new Node(x, 0, z));
        Pathfinder.Search exact = new Pathfinder.Search(w, START, 32, 0, 3, 50000, new Options(3, true)), quick = new Pathfinder.Search(w, START, 32, 0, 3, 50000, new Options(3, true, true), 4, 2);
        while (!exact.step(100)) { }
        while (!quick.step(100)) { }
        Result a = exact.result(), b = quick.result();
        assertTrue(a.complete() && b.complete());
        Node end = b.path().get(b.path().size() - 1);
        assertTrue(Math.abs(end.x() - 32) <= 2 && Math.abs(end.z() - 3) <= 2);
        assertTrue(b.visited() < a.visited());
    }
}
