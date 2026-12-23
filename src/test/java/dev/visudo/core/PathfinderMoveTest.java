package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.Pathfinder.Node;
import dev.visudo.core.Pathfinder.Options;
import dev.visudo.core.Pathfinder.Result;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/** Ladders, gap jumps, diagonal steps, water and doors. */
public class PathfinderMoveTest {
    private static final class World implements Pathfinder.Terrain {
        final Set<Node> blocks = new HashSet<>(), holes = new HashSet<>(), water = new HashSet<>(), ladders = new HashSet<>();
        final Map<Node, Integer> doors = new HashMap<>();

        @Override
        public boolean solid(int x, int y, int z) {
            Node n = new Node(x, y, z);
            if (holes.contains(n) || water.contains(n)) return false;
            return y <= -1 || blocks.contains(n);
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return false;
        }

        @Override
        public boolean water(int x, int y, int z) {
            return water.contains(new Node(x, y, z));
        }

        @Override
        public boolean climbable(int x, int y, int z) {
            return ladders.contains(new Node(x, y, z));
        }

        @Override
        public int doorAxis(int x, int y, int z) {
            return doors.getOrDefault(new Node(x, y, z), -1);
        }
    }

    private static final Node START = new Node(0, 0, 0);

    private static Result find(World w, Node start, int x, int y, int z, Options o) {
        return Pathfinder.find(w, start, x, y, z, 6000, o);
    }

    @Test
    public void laddersAreClimbed() {
        World w = new World();
        for (int z = -100; z <= 100; z++) for (int x = 5; x <= 7; x++) for (int y = 0; y <= 3; y++) w.blocks.add(new Node(x, y, z));
        for (int y = 0; y <= 3; y++) w.ladders.add(new Node(4, y, 0));
        Result r = find(w, START, 6, 4, 0, Pathfinder.DEFAULT);
        assertTrue(r.complete());
        assertTrue(r.path().contains(new Node(4, 3, 0)));
    }

    @Test
    public void oneBlockGapsAreJumped() {
        World w = new World();
        for (int z = -100; z <= 100; z++) {
            w.holes.add(new Node(5, -1, z));
            w.holes.add(new Node(5, -2, z));
        }
        assertTrue(find(w, START, 10, 0, 0, Pathfinder.DEFAULT).complete());
        assertFalse(find(w, START, 10, 0, 0, new Options(3, false)).complete());
    }

    @Test
    public void diagonalStepUp() {
        World w = new World();
        w.blocks.add(new Node(1, 0, 1));
        Result r = find(w, START, 1, 1, 1, Pathfinder.DEFAULT);
        assertTrue(r.complete());
        assertEquals(2, r.path().size());
    }

    @Test
    public void waterIsSwumOnlyWhenAllowed() {
        World w = new World();
        for (int z = -100; z <= 100; z++) for (int x = 4; x <= 8; x++) {
            w.water.add(new Node(x, -1, z));
            w.water.add(new Node(x, -2, z));
        }
        assertTrue(find(w, START, 12, 0, 0, Pathfinder.DEFAULT).complete());
        assertFalse(find(w, START, 12, 0, 0, new Options(3, true, false)).complete());
    }

    @Test
    public void waterCatchesAHighDrop() {
        World w = new World();
        for (int y = 0; y < 10; y++) w.blocks.add(new Node(0, y, 0));
        assertFalse(find(w, new Node(0, 10, 0), 3, 0, 0, Pathfinder.DEFAULT).complete());
        w.water.add(new Node(1, -1, 0));
        assertTrue(find(w, new Node(0, 10, 0), 3, 0, 0, Pathfinder.DEFAULT).complete());
    }

    @Test
    public void doorsArePassedAlongTheirAxis() {
        World w = new World();
        for (int z = -100; z <= 100; z++) for (int y = 0; y <= 2; y++) if (z != 0 || y == 2) w.blocks.add(new Node(5, y, z));
        w.doors.put(new Node(5, 0, 0), 0);
        w.doors.put(new Node(5, 1, 0), 0);
        Result r = find(w, START, 10, 0, 0, Pathfinder.DEFAULT);
        assertTrue(r.complete());
        assertTrue(r.path().contains(new Node(5, 0, 0)));
        w.doors.put(new Node(5, 0, 0), 1);
        w.doors.put(new Node(5, 1, 0), 1);
        assertFalse(find(w, START, 10, 0, 0, Pathfinder.DEFAULT).complete());
    }
}
