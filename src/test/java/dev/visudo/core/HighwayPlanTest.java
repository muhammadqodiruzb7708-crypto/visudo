package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import dev.visudo.core.HighwayPlan.Action;
import dev.visudo.core.HighwayPlan.Cell;
import dev.visudo.core.HighwayPlan.Kind;
import dev.visudo.core.HighwayPlan.Task;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class HighwayPlanTest {
    private static final HighwayPlan.World EMPTY = (x, y, z) -> HighwayPlan.AIR;

    private static long count(List<Cell> cells, Kind k) {
        return cells.stream().filter(c -> c.kind() == k).count();
    }

    @Test
    public void sliceHasFloorRailsAndFreeSpace() {
        HighwayPlan p = new HighwayPlan(10, 64, 20, 1, 0, 4, 4, true);
        List<Cell> cells = p.cells(0);
        assertEquals(4, count(cells, Kind.FLOOR));
        assertEquals(2, count(cells, Kind.RAIL));
        // two rail columns with 3 free blocks above the rail, two open columns with 4
        assertEquals(2 * 3 + 2 * 4, count(cells, Kind.CLEAR));
        assertEquals(20, cells.size());
    }

    @Test
    public void eastRoadLiesAlongXAndWidthIsToTheRight() {
        HighwayPlan p = new HighwayPlan(10, 64, 20, 1, 0, 4, 4, true);
        assertEquals(1, p.left);
        assertEquals(2, p.right);
        Set<Integer> floorZ = new HashSet<>();
        for (Cell c : p.cells(3)) {
            if (c.kind() == Kind.FLOOR) {
                assertEquals(63, c.y());
                assertEquals(13, c.x());
                floorZ.add(c.z());
            }
        }
        assertEquals(Set.of(19, 20, 21, 22), floorZ); // right of east is south, +z
    }

    @Test
    public void railsSitOnTheOuterColumnsOnly() {
        HighwayPlan p = new HighwayPlan(0, 0, 0, 0, 1, 5, 3, true);
        for (Cell c : p.cells(2)) {
            if (c.kind() == Kind.RAIL) {
                assertEquals(0, c.y());
                assertTrue(c.x() == -2 || c.x() == 2); // facing south the right hand is west (-x)
                assertEquals(2, c.z());
            }
        }
        assertEquals(2, count(p.cells(2), Kind.RAIL));
        assertEquals(5, count(p.cells(2), Kind.FLOOR));
    }

    @Test
    public void narrowRoadsHaveNoRails() {
        HighwayPlan p = new HighwayPlan(0, 0, 0, 1, 0, 2, 3, true);
        assertFalse(p.rails);
        assertEquals(0, count(p.cells(0), Kind.RAIL));
        assertEquals(2 * 3, count(p.cells(0), Kind.CLEAR));
    }

    @Test
    public void everyDirectionGivesDistinctCellsOfTheSameCount() {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            HighwayPlan p = new HighwayPlan(5, 70, -3, d[0], d[1], 6, 5, true);
            Set<String> seen = new HashSet<>();
            for (int k = 0; k < 4; k++) {
                List<Cell> cells = p.cells(k);
                assertEquals(6 + 2 + 2 * 4 + 4 * 5, cells.size());
                for (Cell c : cells) {
                    assertTrue("duplicate " + c, seen.add(c.x() + "," + c.y() + "," + c.z()));
                    assertEquals(k, p.slice(c.x(), c.z()));
                    assertTrue(Math.abs(p.lateral(c.x() + 0.5, c.z() + 0.5)) <= 3.0 + 1e-9);
                }
            }
        }
    }

    @Test
    public void sliceAndLateralOfAPosition() {
        HighwayPlan p = new HighwayPlan(10, 64, 20, 0, -1, 4, 4, true); // north: -z
        assertEquals(0, p.slice(10.5, 20.5));
        assertEquals(3, p.slice(10.5, 17.2));
        assertEquals(-1, p.slice(10.5, 21.0));
        assertEquals(0.0, p.lateral(10.5, 20.5), 1e-12);
        assertEquals(-1.0, p.lateral(9.5, 20.5), 1e-12); // facing north the right hand is east (+x), so west is left
        assertEquals(1.0, p.lateral(11.5, 20.5), 1e-12);
    }

    @Test
    public void anEmptyWorldNeedsFloorAndRailsButNoDigging() {
        HighwayPlan p = new HighwayPlan(0, 0, 0, 1, 0, 4, 4, true);
        List<Task> t = p.tasks(0, 0, EMPTY);
        assertEquals(6, t.size());
        assertTrue(t.stream().allMatch(x -> x.action() == Action.PLACE));
        assertTrue(p.completed(EMPTY, 5) == 0);
    }

    @Test
    public void solidBlocksInTheFreeSpaceAreDugTopDownAndFirst() {
        HighwayPlan p = new HighwayPlan(0, 0, 0, 1, 0, 4, 4, true);
        HighwayPlan.World w = (x, y, z) -> y >= 0 && y <= 2 && x == 1 && z == 0 ? HighwayPlan.SOLID : HighwayPlan.AIR;
        List<Task> t = p.tasks(0, 1, w);
        assertEquals(Action.DIG, t.get(0).action());
        assertEquals(Action.DIG, t.get(1).action());
        assertEquals(Action.DIG, t.get(2).action());
        assertEquals(2, t.get(0).cell().y());
        assertEquals(1, t.get(1).cell().y());
        assertEquals(0, t.get(2).cell().y());
        assertEquals(Action.PLACE, t.get(3).action());
        long digs = t.stream().filter(x -> x.action() == Action.DIG).count();
        assertEquals(3, digs);
    }

    @Test
    public void unbreakableBlocksAreReportedAsBlocked() {
        HighwayPlan p = new HighwayPlan(0, 0, 0, 1, 0, 4, 4, true);
        HighwayPlan.World w = (x, y, z) -> x == 2 && y == 1 && z == 0 ? HighwayPlan.HARD : HighwayPlan.AIR;
        List<Task> t = p.tasks(2, 2, w);
        assertEquals(1, t.stream().filter(x -> x.action() == Action.BLOCKED).count());
    }

    @Test
    public void aFinishedRoadNeedsNothing() {
        HighwayPlan p = new HighwayPlan(0, 0, 0, 1, 0, 4, 4, true);
        HighwayPlan.World built = (x, y, z) -> {
            for (int k = 0; k < 6; k++) {
                for (Cell c : p.cells(k)) {
                    if (c.x() == x && c.y() == y && c.z() == z) return c.kind() == Kind.CLEAR ? HighwayPlan.AIR : HighwayPlan.SOLID;
                }
            }
            return HighwayPlan.AIR;
        };
        assertTrue(p.tasks(0, 5, built).isEmpty());
        assertEquals(6, p.completed(built, 6));
    }

    @Test
    public void liquidIsFilledForTheFloorAndLeftAloneInTheFreeSpace() {
        assertEquals(Action.PLACE, HighwayPlan.need(Kind.FLOOR, HighwayPlan.LIQUID));
        assertNull(HighwayPlan.need(Kind.CLEAR, HighwayPlan.LIQUID));
        assertNull(HighwayPlan.need(Kind.FLOOR, HighwayPlan.SOLID));
        assertNull(HighwayPlan.need(Kind.RAIL, HighwayPlan.HARD));
    }

    @Test(expected = IllegalArgumentException.class)
    public void diagonalsAreRefused() {
        new HighwayPlan(0, 0, 0, 1, 1, 4, 4, true);
    }

    @Test(expected = IllegalArgumentException.class)
    public void tooLowRoofIsRefused() {
        new HighwayPlan(0, 0, 0, 1, 0, 4, 1, true);
    }
}
