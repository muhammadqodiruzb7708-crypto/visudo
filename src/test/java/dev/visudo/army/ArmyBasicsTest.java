package dev.visudo.army;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class ArmyBasicsTest {
    @Test
    public void boxPutsCornersInOrder() {
        Box b = new Box(5, 9, -3, 1, 2, 4);
        assertEquals(1, b.x1());
        assertEquals(5, b.x2());
        assertEquals(2, b.y1());
        assertEquals(-3, b.z1());
        assertEquals(5L * 8 * 8, b.volume());
        assertTrue(b.contains(1, 2, -3));
        assertFalse(b.contains(6, 2, -3));
    }

    @Test
    public void splitCutsTheLongerSideWithoutGapsOrOverlap() {
        Box b = new Box(0, 0, 0, 9, 2, 3);
        List<Box> parts = b.split(3);
        assertEquals(3, parts.size());
        long sum = 0;
        int expectedStart = 0;
        for (Box p : parts) {
            assertEquals(expectedStart, p.x1());
            expectedStart = p.x2() + 1;
            sum += p.volume();
        }
        assertEquals(b.volume(), sum);
        assertEquals(10, expectedStart);
        assertEquals(4, parts.get(0).sizeX());
        assertEquals(3, parts.get(2).sizeX());
    }

    @Test
    public void splitNeverMakesMorePartsThanColumns() {
        assertEquals(2, new Box(0, 0, 0, 1, 5, 0).split(8).size());
        assertEquals(1, new Box(0, 0, 0, 0, 0, 0).split(4).size());
        // along z when z is longer
        List<Box> z = new Box(0, 0, 0, 2, 0, 7).split(2);
        assertEquals(4, z.get(0).sizeZ());
        assertEquals(3, z.get(0).sizeX());
    }

    @Test
    public void shapesPickTheRightCells() {
        Box b = new Box(0, 0, 0, 4, 3, 4);
        int hollow = 0, walls = 0, floor = 0, roof = 0, solid = 0;
        for (int x = 0; x <= 4; x++) for (int y = 0; y <= 3; y++) for (int z = 0; z <= 4; z++) {
            if (Shape.HOLLOW.contains(b, x, y, z)) hollow++;
            if (Shape.WALLS.contains(b, x, y, z)) walls++;
            if (Shape.FLOOR.contains(b, x, y, z)) floor++;
            if (Shape.ROOF.contains(b, x, y, z)) roof++;
            if (Shape.SOLID.contains(b, x, y, z)) solid++;
        }
        assertEquals(100, solid);
        assertEquals(25, floor);
        assertEquals(25, roof);
        assertEquals(16 * 4, walls);
        assertEquals(100 - 3 * 2 * 3, hollow);
    }

    @Test
    public void cellsAreOrderedAndFilteredByShapeOfTheWholeBox() {
        Box full = new Box(0, 0, 0, 3, 1, 0);
        int[] up = Cells.list(full, full, Shape.SOLID, false);
        assertEquals(8 * 3, up.length);
        assertEquals(0, up[1]);
        assertEquals(1, up[up.length - 2]);
        int[] down = Cells.list(full, full, Shape.SOLID, true);
        assertEquals(1, down[1]);
        // a slab of a hollow box keeps the outline of the whole box: only the end columns of the slab at x=0..1
        Box slab = new Box(0, 0, 0, 1, 1, 0);
        int[] walls = Cells.list(full, slab, Shape.WALLS, false);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < walls.length; i += 3) seen.add(walls[i] + "," + walls[i + 1] + "," + walls[i + 2]);
        assertEquals(4, seen.size()); // z1==z2==0 so every cell of the slab is on a wall
        Box big = new Box(0, 0, 0, 4, 0, 4);
        int[] inner = Cells.list(big, new Box(1, 0, 1, 3, 0, 3), Shape.WALLS, false);
        assertEquals(0, inner.length);
    }

    @Test
    public void formationGivesDistinctSlotsAroundTheCentre() {
        List<double[]> s = Formation.spread(10, 20, 10, 1.5);
        assertEquals(10, s.size());
        assertArrayEquals(new double[] {10, 20}, s.get(0), 1e-9);
        for (int i = 0; i < s.size(); i++) for (int j = i + 1; j < s.size(); j++) {
            assertTrue("slots " + i + "," + j + " too close", Math.hypot(s.get(i)[0] - s.get(j)[0], s.get(i)[1] - s.get(j)[1]) > 1.0);
        }
        assertTrue(Formation.spread(0, 0, 0, 1).isEmpty());
    }

    @Test
    public void assignUsesEverySlotOnceAndPrefersNearOnes() {
        double[][] units = {{0, 0}, {10, 0}, {5, 5}};
        List<double[]> slots = List.of(new double[] {9, 0}, new double[] {1, 0}, new double[] {5, 6});
        int[] a = Formation.assign(units, slots);
        assertEquals(1, a[0]);
        assertEquals(0, a[1]);
        assertEquals(2, a[2]);
    }

    @Test
    public void assignWithFewerSlotsLeavesSomeUnitsOut() {
        int[] a = Formation.assign(new double[][] {{0, 0}, {1, 0}, {2, 0}}, List.of(new double[] {0, 0}, new double[] {2, 0}));
        int placed = 0;
        for (int v : a) if (v >= 0) placed++;
        assertEquals(2, placed);
    }

    @Test
    public void stuckNeedsAWholeWindowWithoutProgress() {
        Stuck s = new Stuck(40, 0.5);
        assertFalse(s.check(0, 0, 0));
        assertFalse(s.check(20, 0.1, 0));
        assertTrue(s.check(40, 0.2, 0));
        // moving enough resets the window
        assertFalse(s.check(60, 3, 0));
        assertFalse(s.check(80, 6, 0));
        assertFalse(s.check(81, 6, 0));
        s.reset();
        assertFalse(s.check(100, 6, 0));
    }

    @Test
    public void raysPickTheNearestPointOnTheLine() {
        double[][] pts = {{0, 0, 10}, {0, 0, 5}, {3, 0, 5}, {0, 0, -4}};
        assertEquals(1, Rays.nearest(0, 0, 0, 0, 0, 2, pts, 0.9, 50));
        assertEquals(-1, Rays.nearest(0, 0, 0, 0, 1, 0, pts, 0.9, 50));
        assertEquals(0, Rays.nearest(0, 0, 0, 0, 0, 1, new double[][] {{0.5, 0.5, 10}}, 0.9, 50));
        assertEquals(-1, Rays.nearest(0, 0, 0, 0, 0, 1, new double[][] {{0, 0, 60}}, 0.9, 50));
        assertEquals(-1, Rays.nearest(0, 0, 0, 0, 0, 0, pts, 0.9, 50));
    }

    @Test
    public void breakTimeGrowsWithHardness() {
        assertEquals(-1, BreakTime.ticks(-1));
        assertEquals(2, BreakTime.ticks(0));
        assertEquals(6, BreakTime.ticks(1.5f));
        assertTrue(BreakTime.ticks(50) > BreakTime.ticks(3));
    }

    @Test
    public void rolesAndKindsParse() {
        assertEquals(Role.SOLDIER, Role.parse("Askar"));
        assertEquals(Role.ARCHER, Role.parse(" ARCHER "));
        assertNull(Role.parse("wizard"));
        assertEquals(List.of(Role.SOLDIER), Role.ARCHER.fallbacks());
        assertTrue(Role.WORKER.fallbacks().isEmpty());
        assertEquals(Kind.ATTACK_MOVE, Kind.parse("attack-move"));
        assertEquals(OrderKind.IDLE, OrderKind.parse("stop"));
        assertEquals(Shape.WALLS, Shape.parse("Walls"));
    }
}
