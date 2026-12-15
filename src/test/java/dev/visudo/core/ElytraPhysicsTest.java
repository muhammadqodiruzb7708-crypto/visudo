package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Random;
import org.junit.Test;

public class ElytraPhysicsTest {
    private static final double G = 0.08;

    @Test
    public void lookVectors() {
        V3 s = ElytraPhysics.look(0, 0);
        assertEquals(0, s.x(), 1e-12);
        assertEquals(0, s.y(), 1e-12);
        assertEquals(1, s.z(), 1e-12);
        V3 e = ElytraPhysics.look(-90, 0);
        assertEquals(1, e.x(), 1e-12);
        assertEquals(0, e.z(), 1e-12);
        V3 up = ElytraPhysics.look(37, -90);
        assertEquals(1, up.y(), 1e-12);
        assertEquals(1, ElytraPhysics.look(123, -41).length(), 1e-12);
    }

    @Test
    public void levelFlightValuesFollowTheGameFormula() {
        // delta (0,0,0.5), looking level: gravity -0.02 (0.08 * (-1 + 0.75)), then the downward push 0.002 along the look
        // (z 0.502), then the turn pulls the speed back towards the old horizontal speed 0.5: 0.502 - 0.0002
        V3 r = ElytraPhysics.rules(new V3(0, 0, 0.5), new V3(0, 0, 1), 0, G);
        assertEquals(0, r.x(), 1e-12);
        assertEquals(-0.018, r.y(), 1e-12);
        assertEquals(0.5018, r.z(), 1e-12);
        V3 a = ElytraPhysics.afterTick(new V3(0, 0, 0.5), new V3(0, 0, 1), 0, G);
        assertEquals(0.5018 * 0.99, a.z(), 1e-12);
        assertEquals(-0.018 * 0.98, a.y(), 1e-12);
    }

    @Test
    public void lookingUpTradesSpeedForHeight() {
        double pitch = Math.toRadians(-30);
        V3 look = ElytraPhysics.look(0, -30);
        V3 r = ElytraPhysics.afterTick(new V3(0, 0, 1.0), look, pitch, G);
        assertTrue("climbs", r.y() > 0);
        assertTrue("slows", r.z() < 1.0);
    }

    @Test
    public void lookingDownSpeedsUp() {
        double pitch = Math.toRadians(40);
        V3 look = ElytraPhysics.look(0, 40);
        V3 r = ElytraPhysics.afterTick(new V3(0, -0.5, 0.5), look, pitch, G);
        assertTrue(r.z() > 0.5);
        assertTrue(r.y() < -0.3);
    }

    @Test
    public void solveUndoesAfterTickOnRandomFlights() {
        Random rnd = new Random(7);
        for (int i = 0; i < 400; i++) {
            double yaw = rnd.nextDouble() * 360 - 180, pitch = rnd.nextDouble() * 160 - 80;
            V3 look = ElytraPhysics.look(yaw, pitch);
            V3 move = new V3(rnd.nextDouble() * 3 - 1.5, rnd.nextDouble() * 1.6 - 0.8, rnd.nextDouble() * 3 - 1.5);
            double res = ElytraPhysics.residual(move, look, Math.toRadians(pitch), G);
            assertTrue("residual " + res + " yaw " + yaw + " pitch " + pitch + " move " + move, res < 1e-6);
        }
    }

    @Test
    public void hoverIsReachable() {
        for (double pitch : new double[] {-60, -20, 0, 15, 45, 80}) {
            V3 look = ElytraPhysics.look(25, pitch);
            double res = ElytraPhysics.residual(V3.ZERO, look, Math.toRadians(pitch), G);
            assertTrue("hover residual " + res + " at pitch " + pitch, res < 1e-6);
            V3 start = ElytraPhysics.solve(V3.ZERO, look, Math.toRadians(pitch), G);
            assertTrue("hover start is small " + start, start.length() < 0.2);
        }
    }

    @Test
    public void straightUpAndDown() {
        for (double pitch : new double[] {-90, 90}) {
            V3 look = ElytraPhysics.look(0, pitch);
            double res = ElytraPhysics.residual(new V3(0, 0.5, 0), look, Math.toRadians(pitch), G);
            assertTrue("residual " + res, res < 1e-6);
        }
    }

    @Test
    public void followedForTenTicksTheStepsAreTheWantedOnes() {
        // run the "game" with the solved start velocity for 10 ticks: the position must advance by exactly 10 wanted steps
        V3 want = new V3(0.7, 0.1, -0.4);
        double yaw = 0, pitch = 10;
        V3 look = ElytraPhysics.look(yaw, pitch);
        V3 pos = V3.ZERO;
        for (int i = 0; i < 10; i++) {
            V3 delta = ElytraPhysics.solve(want, look, Math.toRadians(pitch), G);
            pos = pos.plus(ElytraPhysics.afterTick(delta, look, Math.toRadians(pitch), G));
        }
        assertEquals(7.0, pos.x(), 1e-6);
        assertEquals(1.0, pos.y(), 1e-6);
        assertEquals(-4.0, pos.z(), 1e-6);
    }

    @Test
    public void desiredFromKeys() {
        V3 look = ElytraPhysics.look(0, 0);
        V3 f = ElytraControl.desired(look, 0, 1, 0, 0, 1.0, 0.6, true);
        assertEquals(1.0, f.z(), 1e-9);
        assertEquals(0, f.x(), 1e-9);
        V3 back = ElytraControl.desired(look, 0, -1, 0, 0, 1.0, 0.6, true);
        assertEquals(-1.0, back.z(), 1e-9);
        V3 left = ElytraControl.desired(look, 0, 0, 1, 0, 1.0, 0.6, true);
        assertEquals(1.0, left.x(), 1e-9);
        V3 up = ElytraControl.desired(look, 0, 0, 0, 1, 1.0, 0.6, true);
        assertEquals(0.6, up.y(), 1e-9);
        V3 none = ElytraControl.desired(look, 0, 0, 0, 0, 1.0, 0.6, true);
        assertEquals(0, none.length(), 1e-12);
        V3 diag = ElytraControl.desired(look, 0, 1, 1, 0, 1.0, 0.6, true);
        assertEquals(1.0, diag.length(), 1e-9);
        V3 mixed = ElytraControl.desired(look, 0, 1, 0, 1, 1.0, 0.6, false);
        assertTrue(mixed.length() <= 1.0 + 1e-9);
    }

    @Test
    public void followPitchOnlyChangesTheClimb() {
        V3 look = ElytraPhysics.look(0, -45);
        V3 follow = ElytraControl.desired(look, 0, 1, 0, 0, 1.0, 0.6, true);
        V3 level = ElytraControl.desired(look, 0, 1, 0, 0, 1.0, 0.6, false);
        assertTrue(follow.y() > 0.5);
        assertEquals(0, level.y(), 1e-12);
        assertEquals(1.0, level.z(), 1e-9);
    }

    @Test
    public void approachNeverStepsMoreThanAccel() {
        V3 cur = new V3(1, 0, 0), target = new V3(-2, 1, 0.5);
        V3 n = ElytraControl.approach(cur, target, 0.15);
        assertEquals(0.15, n.minus(cur).length(), 1e-9);
        assertEquals(target.x(), ElytraControl.approach(target, target, 0.15).x(), 0);
        V3 near = ElytraControl.approach(new V3(0, 0, 0), new V3(0.1, 0, 0), 0.15);
        assertEquals(0.1, near.x(), 1e-12);
    }

    @Test
    public void brakeLimitEasesToAStop() {
        assertEquals(1.0, ElytraControl.brakeLimit(20, 1.0), 1e-12);
        assertEquals(0, ElytraControl.brakeLimit(1.5, 1.0), 1e-12);
        assertEquals(0, ElytraControl.brakeLimit(0.2, 1.0), 1e-12);
        double prev = 2;
        for (double d = 14; d >= 0; d -= 0.5) {
            double v = ElytraControl.brakeLimit(d, 1.0);
            assertTrue(v <= prev + 1e-12);
            prev = v;
        }
        // simulate approaching a wall 30 blocks away: never reaches it
        double dist = 30, v = 1.0;
        for (int i = 0; i < 300; i++) {
            v = ElytraControl.brakeLimit(dist, 1.0);
            dist -= v;
        }
        assertTrue("stays " + dist + " blocks away", dist >= 1.4);
    }
}
