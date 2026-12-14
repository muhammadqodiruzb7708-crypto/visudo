package dev.visudo.menu;

import static org.junit.Assert.*;

import org.junit.Test;

public class LineTest {
    private static int alpha(Canvas c, int x, int y) {
        return c.px[y * c.w + x] >>> 24;
    }

    @Test
    public void thickHorizontalLineIsSolidInsideAndEmptyOutside() {
        Canvas c = new Canvas();
        c.begin(80, 40);
        c.line(5, 10, 50, 10, 2, 0xFFFFFFFF); // covers y 9..11
        assertEquals(255, alpha(c, 20, 9));
        assertEquals(255, alpha(c, 20, 10));
        assertEquals(0, alpha(c, 20, 8));
        assertEquals(0, alpha(c, 20, 11));
        assertEquals(0, alpha(c, 20, 20));
    }

    @Test
    public void thinLineBetweenPixelRowsSharesItsColourSoftly() {
        Canvas c = new Canvas();
        c.begin(80, 40);
        c.line(5, 10, 50, 10, 1, 0xFFFFFFFF); // exactly between rows 9 and 10
        assertEquals(128, alpha(c, 20, 9), 1);
        assertEquals(128, alpha(c, 20, 10), 1);
    }

    @Test
    public void diagonalLinePassesThroughItsMiddleAndIsSymmetric() {
        Canvas c = new Canvas();
        c.begin(60, 60);
        c.line(10, 10, 40, 40, 2, 0xFF00FF00);
        assertTrue(alpha(c, 25, 25) > 200);
        assertEquals(0, alpha(c, 25, 45));
        assertEquals(0, alpha(c, 45, 25));
        for (int i = 12; i < 38; i++) assertEquals("symmetric about the diagonal at " + i, alpha(c, i, i + 1), alpha(c, i + 1, i), 1);
    }

    @Test
    public void steepLineAndEndCaps() {
        Canvas c = new Canvas();
        c.begin(40, 80);
        c.line(10.5, 5, 10.5, 60, 3, 0xFFFFFFFF);
        assertEquals(255, alpha(c, 10, 30));
        assertEquals(255, alpha(c, 9, 30));
        assertEquals(255, alpha(c, 11, 30));
        assertEquals(0, alpha(c, 14, 30));
        assertTrue("round cap past the end", alpha(c, 10, 4) > 0);
        assertEquals(0, alpha(c, 10, 70));
    }

    @Test
    public void translucentColourAndClipAndDirtyArea() {
        Canvas c = new Canvas();
        c.begin(100, 50);
        c.line(0, 25, 99, 25, 2, 0x80FF0000);
        assertEquals(128, alpha(c, 50, 25), 1);
        int[] d = c.dirty();
        assertNotNull(d);
        assertTrue(d[1] >= 22 && d[3] <= 28);
        c.begin(100, 50);
        assertNull(c.dirty());
        c.line(-50, -50, -10, -10, 2, 0xFFFFFFFF); // fully outside: nothing happens
        assertNull(c.dirty());
        c.line(10, 10, 10, 10, 4, 0xFFFFFFFF); // a point makes a dot
        assertTrue(alpha(c, 10, 10) > 200);
        c.line(Double.NaN, 0, 5, 5, 2, 0xFFFFFFFF); // bad input is ignored
    }
}
