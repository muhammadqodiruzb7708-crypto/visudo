package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.Trips.Goal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import org.junit.Test;

public class RoutePlanTest {
    private static Goal at(int x) {
        return new Goal(x, 0, 0);
    }

    @Test
    public void spiralVisitsEveryCornerOnce() {
        for (int rings = 1; rings <= 3; rings++) {
            List<Goal> s = RoutePlan.spiral(0, 0, rings, 10, 0);
            int side = 2 * rings + 1;
            assertEquals(side * side - 1, s.size());
            assertEquals(s.size(), new HashSet<>(s).size());
            assertFalse(s.contains(new Goal(0, 0, 0)));
            for (Goal g : s) assertTrue(Math.abs(g.x()) <= rings * 10 && Math.abs(g.z()) <= rings * 10);
        }
    }

    @Test
    public void wanderStaysInside() {
        for (Goal g : RoutePlan.wander(100, -100, 20, 50, new Random(3), 0)) {
            assertTrue(Math.abs(g.x() - 100) <= 20 && Math.abs(g.z() + 100) <= 20);
        }
    }

    @Test
    public void fewPointsGetTheShortestOrder() {
        assertEquals(List.of(at(10), at(20), at(30)), RoutePlan.shortOrder(0, 0, List.of(at(30), at(10), at(20))));
        // nearest first would go 1, then back to -2, then far to 10
        assertEquals(List.of(at(-2), at(1), at(10)), RoutePlan.shortOrder(0, 0, List.of(at(10), at(1), at(-2))));
    }

    @Test
    public void manyPointsOnALineAreSorted() {
        List<Goal> sorted = new ArrayList<>();
        for (int i = 1; i <= 20; i++) sorted.add(at(i * 5));
        List<Goal> mixed = new ArrayList<>(sorted);
        Collections.shuffle(mixed, new Random(9));
        assertEquals(sorted, RoutePlan.shortOrder(0, 0, mixed));
    }
}
