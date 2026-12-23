package dev.visudo.core;

import static org.junit.Assert.*;

import org.junit.Test;

public class ProjectionTest {
    private static final double W = 1280, H = 720;

    private static Projection.Point p(double dx, double dy, double dz, double yaw, double pitch) {
        return Projection.project(dx, dy, dz, yaw, pitch, 70, W, H, 20);
    }

    @Test
    public void straightAheadIsTheCentre() {
        Projection.Point a = p(0, 0, 10, 0, 0);
        assertTrue(a.onScreen());
        assertEquals(W / 2, a.x(), 1e-6);
        assertEquals(H / 2, a.y(), 1e-6);
        Projection.Point west = p(-10, 0, 0, 90, 0);
        assertEquals(W / 2, west.x(), 1e-6);
        assertEquals(H / 2, west.y(), 1e-6);
        Projection.Point down = p(0, -10, 0, 0, 90);
        assertEquals(W / 2, down.x(), 1e-6);
        assertEquals(H / 2, down.y(), 1e-6);
    }

    @Test
    public void rightIsRightAndUpIsUp() {
        // facing south, the right-hand side is west (-x)
        assertTrue(p(-2, 0, 10, 0, 0).x() > W / 2);
        assertTrue(p(2, 0, 10, 0, 0).x() < W / 2);
        assertTrue(p(0, 2, 10, 0, 0).y() < H / 2);
        assertTrue(p(0, -2, 10, 0, 0).y() > H / 2);
        // turned to face west, the right-hand side is north (-z)
        assertTrue(p(-10, 0, -2, 90, 0).x() > W / 2);
        // looking up a little, something level in front appears below the centre
        assertTrue(p(0, 0, 10, 0, -20).y() > H / 2);
    }

    @Test
    public void edgeOfTheViewMatchesTheFieldOfView() {
        // vertical fov 90, square screen: 45 degrees to the side is exactly the edge
        Projection.Point a = Projection.project(-10, 0, 10, 0, 0, 90, 800, 800, 0);
        assertEquals(800, a.x(), 1e-6);
        assertEquals(400, a.y(), 1e-6);
        assertTrue(a.onScreen());
        Projection.Point b = Projection.project(-10, 0, 10, 0, 0, 90, 1600, 800, 0);
        assertEquals("a wide screen shows more to the side", 1600 * (0.5 + 0.5 * 1.0 / 2.0), b.x(), 1e-6);
    }

    @Test
    public void offScreenPointsSlideToTheEdge() {
        Projection.Point far = p(-30, 0, 10, 0, 0); // far to the right, still in front
        assertFalse(far.onScreen());
        assertFalse(far.behind());
        assertEquals(W - 20, far.x(), 1e-6);
        assertEquals(H / 2, far.y(), 1e-6);
        Projection.Point back = p(0, 0, -10, 0, 0);
        assertFalse(back.onScreen());
        assertTrue(back.behind());
        assertEquals(W / 2, back.x(), 1e-6);
        assertEquals(H - 20, back.y(), 1e-6);
        Projection.Point backRight = p(-5, 0, -5, 0, 0);
        assertTrue(backRight.behind());
        assertEquals(W - 20, backRight.x(), 1e-6);
        Projection.Point backLeft = p(5, 0, -5, 0, 0);
        assertEquals(20, backLeft.x(), 1e-6);
        Projection.Point backAbove = p(0, 5, -5, 0, 0);
        assertEquals("above and behind points up", 20, backAbove.y(), 1e-6);
    }

    @Test
    public void everyResultStaysInsideTheScreen() {
        java.util.Random rnd = new java.util.Random(7);
        for (int i = 0; i < 2000; i++) {
            Projection.Point a = Projection.project((rnd.nextDouble() - 0.5) * 200, (rnd.nextDouble() - 0.5) * 100, (rnd.nextDouble() - 0.5) * 200,
                rnd.nextDouble() * 360 - 180, rnd.nextDouble() * 180 - 90, 30 + rnd.nextDouble() * 100, W, H, 24);
            assertTrue(a.x() >= 24 - 1e-6 && a.x() <= W - 24 + 1e-6);
            assertTrue(a.y() >= 24 - 1e-6 && a.y() <= H - 24 + 1e-6);
            assertFalse(Double.isNaN(a.x()) || Double.isNaN(a.y()));
        }
    }

    @Test
    public void boxAheadIsCentredAndShrinksWithDistance() {
        Projection.Rect near = Projection.rect(0, -0.9, 5, 0.3, 1.8, 0, 0, 70, W, H);
        Projection.Rect far = Projection.rect(0, -0.9, 20, 0.3, 1.8, 0, 0, 70, W, H);
        assertNotNull(near);
        assertNotNull(far);
        assertEquals(W / 2, (near.x0() + near.x1()) / 2, 1e-6);
        assertEquals(H / 2, (near.y0() + near.y1()) / 2, 1e-6);
        assertTrue(near.width() > 0 && near.height() > near.width());
        assertTrue("four times farther is about four times smaller", Math.abs(near.height() / far.height() - 4) < 0.2);
    }

    @Test
    public void boxBehindTheCameraIsNull() {
        assertNull(Projection.rect(0, 0, -10, 0.3, 1.8, 0, 0, 70, W, H));
        assertNull(Projection.rect(0, 0, 0.1, 0.3, 1.8, 0, 0, 70, W, H));
    }

    @Test
    public void boxOnTheRightIsOnTheRight() {
        Projection.Rect r = Projection.rect(-4, -0.9, 10, 0.3, 1.8, 0, 0, 70, W, H); // facing south, west is on the right
        assertNotNull(r);
        assertTrue(r.x0() > W / 2);
    }
    @Test
    public void cornersMatchTheRectAndKnowTheirDepth() {
        double[] c = Projection.boxCorners(0, -0.9, 5, 0.3, 1.8, 0, 0, 70, W, H);
        Projection.Rect r = Projection.rect(0, -0.9, 5, 0.3, 1.8, 0, 0, 70, W, H);
        assertNotNull(c);
        assertEquals(24, c.length);
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            minX = Math.min(minX, c[i * 3]);
            maxX = Math.max(maxX, c[i * 3]);
            minY = Math.min(minY, c[i * 3 + 1]);
            maxY = Math.max(maxY, c[i * 3 + 1]);
            assertTrue(c[i * 3 + 2] > 4 && c[i * 3 + 2] < 6);
        }
        assertEquals(r.x0(), minX, 1e-6);
        assertEquals(r.x1(), maxX, 1e-6);
        assertEquals(r.y0(), minY, 1e-6);
        assertEquals(r.y1(), maxY, 1e-6);
        assertTrue("the top is above the bottom on the screen", c[2 * 3 + 1] < c[0 * 3 + 1]);
    }

    @Test
    public void cornersOfABoxBehindAreNull() {
        assertNull(Projection.boxCorners(0, 0, -10, 0.3, 1.8, 0, 0, 70, W, H));
    }
}
