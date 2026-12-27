package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Model ma'lum vanilla qiymatlariga mos kelishi kerak. */
public class PlayerPhysicsTest {
    private static final PlayerPhysics.Blocks FLOOR = (x, y, z) -> y < 0;

    private static PlayerPhysics.State standing() {
        PlayerPhysics.State s = new PlayerPhysics.State();
        s.onGround = true;
        return s;
    }

    @Test
    public void jumpReachesVanillaHeight() {
        PlayerPhysics.State s = standing();
        double top = 0;
        for (int i = 0; i < 20; i++) {
            PlayerPhysics.tick(s, FLOOR, 0, 0, 0, false, i == 0, 0.6);
            top = Math.max(top, s.y);
        }
        assertEquals(1.2522, top, 0.001);
        assertTrue(s.onGround);
    }

    private static double speed(boolean sprint) {
        PlayerPhysics.State s = standing();
        double before = 0;
        for (int i = 0; i < 40; i++) {
            before = s.z;
            PlayerPhysics.tick(s, FLOOR, 1, 0, 0, sprint, false, 0.6);
        }
        return s.z - before;
    }

    @Test
    public void walkAndSprintSpeeds() {
        assertEquals(0.2159, speed(false), 0.001);
        assertEquals(0.2806, speed(true), 0.001);
    }

    @Test
    public void wallStopsThePlayer() {
        PlayerPhysics.Blocks wall = (x, y, z) -> y < 0 || z == 2;
        PlayerPhysics.State s = standing();
        for (int i = 0; i < 40; i++) PlayerPhysics.tick(s, wall, 1, 0, 0, true, false, 0.6);
        assertEquals(1.7, s.z, 1.0E-6);
    }

    @Test
    public void longFallLandsOnTheFloorAndCountsDistance() {
        PlayerPhysics.State s = new PlayerPhysics.State();
        s.y = 20;
        double fallen = 0;
        for (int i = 0; i < 100 && !s.onGround; i++) {
            fallen = s.fall;
            PlayerPhysics.tick(s, FLOOR, 0, 0, 0, false, false, 0.6);
        }
        assertTrue(s.onGround);
        assertEquals(0, s.y, 1.0E-6);
        assertTrue(fallen > 17 && fallen < 20);
    }
}
