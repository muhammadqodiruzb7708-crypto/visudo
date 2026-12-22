package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.Trips.Goal;
import org.junit.Test;

public class TripsTest {
    private static final Goal A = new Goal(1, 0, 1), B = new Goal(2, 0, 2);

    @Test
    public void queuedPointsComeInOrder() {
        Trips t = new Trips();
        t.add(B);
        assertEquals(B, t.arrived(A));
        assertNull(t.arrived(B));
        assertEquals(2, t.history().size());
    }

    @Test
    public void patrolGoesRoundUntilCleared() {
        Trips t = new Trips();
        t.add(B);
        assertTrue(t.togglePatrol());
        assertEquals(B, t.arrived(A));
        assertEquals(A, t.arrived(B));
        assertEquals(B, t.arrived(A));
        t.clear();
        assertNull(t.arrived(B));
        assertFalse(t.patrolling());
    }

    @Test
    public void historyIsShort() {
        Trips t = new Trips();
        for (int i = 0; i < 25; i++) t.arrived(A);
        assertEquals(10, t.history().size());
    }

    @Test
    public void sums() {
        assertEquals(new Goal(0, 5, 10), Trips.ahead(0.5, 0.5, 0, 10, 5));
        assertEquals(new Goal(10, 5, 0), Trips.ahead(0.5, 0.5, -90, 10, 5));
        assertEquals(-2, Trips.convert(-9, true));
        assertEquals(24, Trips.convert(3, false));
        assertEquals(75, Trips.percent(100, 25));
        assertEquals(10, Trips.etaSeconds(43, 0, 0));
    }
}
