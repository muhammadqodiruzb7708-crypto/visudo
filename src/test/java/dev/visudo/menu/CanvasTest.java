package dev.visudo.menu;

import static org.junit.Assert.*;

import org.junit.Test;

public class CanvasTest {
    private static Canvas canvas(int w, int h) {
        Canvas c = new Canvas();
        c.begin(w, h);
        return c;
    }

    @Test
    public void opaqueQuadIsWrittenAsIs() {
        Canvas c = canvas(8, 8);
        c.quad(2, 2, 3, 2, 0xFF336699);
        assertEquals(0xFF336699, c.px[2 * 8 + 2]);
        assertEquals(0xFF336699, c.px[3 * 8 + 4]);
        assertEquals(0, c.px[2 * 8 + 5]);
        assertEquals(0, c.px[4 * 8 + 2]);
    }

    @Test
    public void translucentOverOpaqueMixes() {
        Canvas c = canvas(4, 4);
        c.quad(0, 0, 4, 4, 0xFF000000);
        c.quad(0, 0, 4, 4, 0x80FFFFFF);
        int p = c.px[0];
        assertEquals(0xFF, p >>> 24);
        int r = (p >> 16) & 255;
        assertTrue("half white over black is mid grey, got " + r, r >= 126 && r <= 130);
    }

    @Test
    public void translucentOverNothingKeepsItsColourWhenReadBackAsStraight() {
        Canvas c = canvas(4, 4);
        c.quad(1, 1, 1, 1, 0x60FF8040);
        int s = Canvas.straight(c.px[1 * 4 + 1]);
        assertEquals(0x60, s >>> 24);
        assertTrue(Math.abs(((s >> 16) & 255) - 0xFF) <= 2);
        assertTrue(Math.abs(((s >> 8) & 255) - 0x80) <= 3);
        assertTrue(Math.abs((s & 255) - 0x40) <= 3);
    }

    @Test
    public void twoLayersOfTheSameTranslucentColourStayTheSameColour() {
        Canvas c = canvas(4, 4);
        c.quad(0, 0, 4, 4, 0x50204080);
        c.quad(0, 0, 4, 4, 0x50204080);
        int s = Canvas.straight(c.px[5]);
        assertTrue("alpha grows", (s >>> 24) > 0x50);
        assertTrue(Math.abs(((s >> 16) & 255) - 0x20) <= 3);
        assertTrue(Math.abs(((s >> 8) & 255) - 0x40) <= 3);
        assertTrue(Math.abs((s & 255) - 0x80) <= 3);
    }

    @Test
    public void clipLimitsDrawing() {
        Canvas c = canvas(10, 10);
        c.clip(2, 2, 5, 5);
        c.quad(0, 0, 10, 10, 0xFFFFFFFF);
        assertEquals(0, c.px[1 * 10 + 1]);
        assertEquals(0xFFFFFFFF, c.px[3 * 10 + 3]);
        assertEquals(0, c.px[6 * 10 + 6]);
        c.unclip();
        c.quad(0, 0, 1, 1, 0xFFFFFFFF);
        assertEquals(0xFFFFFFFF, c.px[0]);
    }

    @Test
    public void dirtyAreaFollowsWhatWasDrawnAndIsClearedNextFrame() {
        Canvas c = canvas(20, 20);
        assertNull(c.dirty());
        c.quad(4, 5, 6, 3, 0xFFFFFFFF);
        assertArrayEquals(new int[]{4, 5, 10, 8}, c.dirty());
        c.begin(20, 20);
        assertEquals(0, c.px[5 * 20 + 4]);
        assertNull(c.dirty());
    }

    @Test
    public void drawingOutsideTheCanvasIsIgnored() {
        Canvas c = canvas(6, 6);
        c.quad(-5, -5, 4, 4, 0xFFFFFFFF);
        c.quad(10, 10, 4, 4, 0xFFFFFFFF);
        assertNull(c.dirty());
        c.quad(-2, -2, 4, 4, 0xFFFFFFFF);
        assertArrayEquals(new int[]{0, 0, 2, 2}, c.dirty());
    }

    @Test
    public void maskTintsByCoverage() {
        Canvas c = canvas(6, 4);
        c.quad(0, 0, 6, 4, 0xFF000000);
        byte[] cov = {(byte) 255, 0, (byte) 128};
        c.mask(cov, 3, 1, 1, 1, 0xFFFFFFFF);
        assertEquals(0xFFFFFFFF, c.px[1 * 6 + 1]);
        assertEquals(0xFF000000, c.px[1 * 6 + 2]);
        int mid = (c.px[1 * 6 + 3] >> 16) & 255;
        assertTrue("half coverage is mid grey, got " + mid, mid >= 126 && mid <= 130);
    }

    @Test
    public void resizeKeepsFlatColourAndTransparency() {
        int[] src = new int[16 * 16];
        java.util.Arrays.fill(src, 0xFF2040C0);
        int[] out = Canvas.resize(src, 16, 16, 6);
        for (int p : out) assertEquals(0xFF2040C0, p);
        int[] clear = Canvas.resize(new int[16 * 16], 16, 16, 5);
        for (int p : clear) assertEquals(0, p);
        int[] up = Canvas.resize(src, 16, 16, 40);
        assertEquals(0xFF2040C0, up[20 * 40 + 20]);
    }

    @Test
    public void premultiplyRoundTrips() {
        for (int a : new int[]{16, 64, 128, 200, 254, 255}) {
            int s = (a << 24) | 0x00C86432;
            int back = Canvas.straight(Canvas.premultiply(s));
            assertEquals(a, back >>> 24);
            int tol = a < 32 ? 12 : 3;
            assertTrue(Math.abs(((back >> 16) & 255) - 0xC8) <= tol);
            assertTrue(Math.abs(((back >> 8) & 255) - 0x64) <= tol);
            assertTrue(Math.abs((back & 255) - 0x32) <= tol);
        }
    }
}
