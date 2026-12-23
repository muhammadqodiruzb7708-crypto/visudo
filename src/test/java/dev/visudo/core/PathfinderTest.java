package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.Pathfinder.Node;
import dev.visudo.core.Pathfinder.Result;
import dev.visudo.core.Pathfinder.Terrain;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.Test;

public class PathfinderTest {
    /** A world with a floor of solid blocks at y = -1 and whatever is added on top. */
    private static final class World implements Terrain {
        final Set<Long> solid = new HashSet<>(), avoid = new HashSet<>();
        final int floorY;

        World(int floorY) {
            this.floorY = floorY;
        }

        static long k(int x, int y, int z) {
            return ((long) x << 40) ^ ((long) (y + 500) << 20) ^ (z + 100000L);
        }

        World block(int x, int y, int z) {
            solid.add(k(x, y, z));
            return this;
        }

        World lava(int x, int y, int z) {
            avoid.add(k(x, y, z));
            return this;
        }

        World wall(int x, int y0, int y1, int z0, int z1) {
            for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) block(x, y, z);
            return this;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return y <= floorY || solid.contains(k(x, y, z));
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return avoid.contains(k(x, y, z));
        }
    }

    private static void assertLegal(Terrain t, Result r, Node start, int gx, int gz) {
        assertEquals(start, r.path().get(0));
        for (int i = 1; i < r.path().size(); i++) assertTrue("step " + i + " " + r.path().get(i - 1) + " -> " + r.path().get(i), Pathfinder.legalMove(t, r.path().get(i - 1), r.path().get(i)));
        if (r.complete()) {
            Node last = r.path().get(r.path().size() - 1);
            assertEquals(gx, last.x());
            assertEquals(gz, last.z());
        }
    }

    @Test
    public void straightLine() {
        World w = new World(-1);
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 5000);
        assertTrue(r.complete());
        assertEquals(11, r.path().size());
        assertLegal(w, r, new Node(0, 0, 0), 10, 0);
    }

    @Test
    public void diagonalsAreShorterThanCorners() {
        World w = new World(-1);
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 6, 0, 6, 5000);
        assertTrue(r.complete());
        assertEquals("six diagonal steps", 7, r.path().size());
    }

    @Test
    public void startEqualsGoal() {
        World w = new World(-1);
        Result r = Pathfinder.find(w, new Node(3, 0, 3), 3, 0, 3, 100);
        assertTrue(r.complete());
        assertEquals(1, r.path().size());
    }

    @Test
    public void walksAroundATallWall() {
        World w = new World(-1).wall(5, 0, 1, -3, 3);
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 20000);
        assertTrue(r.complete());
        assertLegal(w, r, new Node(0, 0, 0), 10, 0);
        for (Node n : r.path()) assertFalse("never inside the wall", n.x() == 5 && n.z() >= -3 && n.z() <= 3);
    }

    @Test
    public void stepsOverAOneBlockWall() {
        World w = new World(-1).wall(5, 0, 0, -50, 50);
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 20000);
        assertTrue(r.complete());
        assertLegal(w, r, new Node(0, 0, 0), 10, 0);
        assertTrue("it climbs onto the wall", r.path().stream().anyMatch(n -> n.x() == 5 && n.y() == 1));
    }

    @Test
    public void aLowCeilingStopsTheClimb() {
        // one-block wall long enough to be annoying, but a ceiling above the cell in front of it forbids jumping
        World w = new World(-1).wall(5, 0, 0, -6, 6).wall(4, 2, 2, -6, 6);
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 20000);
        assertTrue(r.complete());
        assertLegal(w, r, new Node(0, 0, 0), 10, 0);
        assertTrue("it goes around instead", r.path().stream().noneMatch(n -> n.x() == 5 && n.y() == 1 && Math.abs(n.z()) <= 6));
    }

    @Test
    public void dropsOfThreeAreFineAndFourAreNot() {
        // start on a pillar, goal on the ground next to it
        World w = new World(-1);
        for (int y = 0; y < 3; y++) w.block(0, y, 0);
        Result down3 = Pathfinder.find(w, new Node(0, 3, 0), 3, 0, 0, 5000);
        assertTrue(down3.complete());
        assertLegal(w, down3, new Node(0, 3, 0), 3, 0);
        World w4 = new World(-1);
        for (int y = 0; y < 4; y++) w4.block(0, y, 0);
        // surround the pillar with a 4-high ring so nothing else leads down
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) if (x != 0 || z != 0) for (int y = 0; y < 4; y++) w4.block(x, y, z);
        Result down4 = Pathfinder.find(w4, new Node(0, 4, 0), 3, 0, 0, 5000);
        assertFalse("a four block fall is not allowed", down4.complete() && down4.path().get(down4.path().size() - 1).y() == 0);
    }

    @Test
    public void lavaIsAvoided() {
        World w = new World(-1);
        for (int z = -3; z <= 3; z++) w.lava(5, 0, z);
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 20000);
        assertTrue(r.complete());
        assertLegal(w, r, new Node(0, 0, 0), 10, 0);
        for (Node n : r.path()) assertFalse(n.x() == 5 && Math.abs(n.z()) <= 3);
    }

    @Test
    public void floorOfLavaIsNeverStoodOn() {
        World w = new World(-1);
        for (int x = 3; x <= 7; x++) for (int z = -300; z <= 300; z++) w.lava(x, -1, z); // the ground itself is lava
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 4000);
        assertFalse("no safe way across", r.complete());
    }

    @Test
    public void unreachableGoalGivesTheClosestApproach() {
        World w = new World(-1).wall(5, 0, 1, -200, 200); // too long to go around within the node budget
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 10, 0, 0, 3000);
        assertFalse(r.complete());
        Node last = r.path().get(r.path().size() - 1);
        assertTrue("it gets next to the wall: " + last, last.x() >= 3);
        assertLegal(w, r, new Node(0, 0, 0), 10, 0);
    }

    @Test
    public void anyLevelGoal() {
        World w = new World(-1);
        for (int y = 0; y < 2; y++) w.block(8, y, 0); // a two block pillar...
        w.block(7, 0, 0); // ...with a one block step in front of it
        Result r = Pathfinder.find(w, new Node(0, 0, 0), 8, Integer.MIN_VALUE, 0, 20000);
        assertTrue(r.complete());
        Node last = r.path().get(r.path().size() - 1);
        assertEquals(8, last.x());
        assertEquals("stands on top of the pillar", 2, last.y());
        assertLegal(w, r, new Node(0, 0, 0), 8, 0);
    }

    @Test
    public void randomWorldsGiveLegalRoutes() {
        Random rnd = new Random(11);
        for (int round = 0; round < 60; round++) {
            World w = new World(-1);
            for (int i = 0; i < 120; i++) {
                int x = rnd.nextInt(30) - 5, z = rnd.nextInt(30) - 5, h = 1 + rnd.nextInt(3);
                for (int y = 0; y < h; y++) w.block(x, y, z);
            }
            for (int i = 0; i < 20; i++) w.lava(rnd.nextInt(30) - 5, 0, rnd.nextInt(30) - 5);
            Node start = new Node(-6, 0, -6); // outside the random area: always standable
            Result r = Pathfinder.find(w, start, 22, Integer.MIN_VALUE, 22, 30000);
            assertLegal(w, r, start, 22, 22);
        }
    }

    /** A world whose wall cells can optionally be dug out and whose water cells can be waded. */
    private static final class DigWorld implements Terrain {
        final World base;
        final Set<Long> diggable = new HashSet<>(), wet = new HashSet<>();
        final boolean dig;

        DigWorld(World base, boolean dig) {
            this.base = base;
            this.dig = dig;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            if (dig && diggable.contains(World.k(x, y, z))) return false;
            return base.solid(x, y, z);
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return base.avoid(x, y, z);
        }

        @Override
        public boolean floor(int x, int y, int z) {
            return base.solid(x, y, z) && !base.avoid(x, y, z);
        }

        @Override
        public boolean wet(int x, int y, int z) {
            return wet.contains(World.k(x, y, z));
        }

        @Override
        public double extra(int x, int y, int z) {
            if (dig && diggable.contains(World.k(x, y, z))) return 4;
            return wet.contains(World.k(x, y, z)) ? 1.2 : 0;
        }

        @Override
        public boolean diggable(int x, int y, int z) {
            return dig && diggable.contains(World.k(x, y, z));
        }
    }

    @Test
    public void wallBlocksUntilItMayBeDug() {
        World w = new World(-1).wall(3, 0, 40, -60, 60); // a wall too long and too high to go around
        DigWorld closed = new DigWorld(w, false);
        Result r = Pathfinder.find(closed, new Node(0, 0, 0), 8, 0, 0, 3000);
        assertFalse(r.complete());
        DigWorld open = new DigWorld(w, true);
        for (int y = 0; y <= 40; y++) for (int z = -60; z <= 60; z++) open.diggable.add(World.k(3, y, z));
        Result d = Pathfinder.find(open, new Node(0, 0, 0), 8, 0, 0, 3000);
        assertTrue(d.complete());
        boolean through = false;
        for (Node n : d.path()) if (n.x() == 3) through = true;
        assertTrue("goes through the wall", through);
        assertTrue("short: straight through", d.path().size() <= 10);
    }

    @Test
    public void shallowWaterIsWadedButDeepWaterIsNot() {
        World w = new World(-1);
        DigWorld d = new DigWorld(w, false);
        for (int z = -60; z <= 60; z++) d.wet.add(World.k(3, 0, z)); // one-deep stream, head in air
        Result r = Pathfinder.find(d, new Node(0, 0, 0), 6, 0, 0, 3000);
        assertTrue(r.complete());
        boolean wades = false;
        for (Node n : r.path()) if (n.x() == 3) wades = true;
        assertTrue(wades);
        DigWorld deep = new DigWorld(w, false);
        for (int z = -60; z <= 60; z++) {
            deep.wet.add(World.k(3, 0, z));
            deep.wet.add(World.k(3, 1, z)); // head under water too: not a place to stand
        }
        Result r2 = Pathfinder.find(deep, new Node(0, 0, 0), 6, 0, 0, 3000);
        assertFalse("deep water is not crossed on foot", r2.complete());
    }

    @Test
    public void diagonalsDoNotCutDiggableCorners() {
        World w = new World(-1).block(1, 0, 0).block(1, 1, 0);
        DigWorld d = new DigWorld(w, true);
        d.diggable.add(World.k(1, 0, 0));
        d.diggable.add(World.k(1, 1, 0));
        assertFalse(Pathfinder.legalMove(d, new Node(0, 0, 0), new Node(1, 0, 1)));
    }
}
