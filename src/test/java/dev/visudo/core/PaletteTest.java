package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PaletteTest {
    @Test
    public void standardKeepsTheBaseColour() {
        assertEquals(0x4FD1FF, Palette.rgb(Palette.DEFAULT, 0xFF4FD1FF, 0, 0, 1));
    }

    @Test
    public void fixedNamesGiveFixedColours() {
        assertEquals(0xFF4D4D, Palette.rgb("Qizil", 0x123456, 5, 0.3, 0.2));
        assertEquals(0xFFFFFF, Palette.rgb("Oq", 0x123456, 5, 0.3, 0.2));
    }

    @Test
    public void everyNameResolvesToAColour() {
        for (String n : Palette.NAMES) {
            int c = Palette.rgb(n, 0x336699, 1.5, 0.1, 0.5);
            assertTrue(n, c >= 0 && c <= 0xFFFFFF);
        }
    }

    @Test
    public void healthGoesFromRedToGreen() {
        int full = Palette.rgb(Palette.HEALTH, 0, 0, 0, 1.0);
        int low = Palette.rgb(Palette.HEALTH, 0, 0, 0, 0.0);
        assertTrue("full health is greener than red", ((full >> 8) & 0xFF) > ((full >> 16) & 0xFF));
        assertTrue("no health is red", ((low >> 16) & 0xFF) > ((low >> 8) & 0xFF));
    }

    @Test
    public void rainbowMovesWithTimeAndPhase() {
        int a = Palette.rgb(Palette.RAINBOW, 0, 0.0, 0.0, 1);
        int b = Palette.rgb(Palette.RAINBOW, 0, 1.0, 0.0, 1);
        int c = Palette.rgb(Palette.RAINBOW, 0, 0.0, 0.5, 1);
        assertNotEquals(a, b);
        assertNotEquals(a, c);
        assertEquals(Palette.rgb(Palette.RAINBOW, 0, 4.0, 0.0, 1), a);
    }

    @Test
    public void hsvPrimaries() {
        assertEquals(0xFF0000, Palette.hsv(0, 1, 1));
        assertEquals(0x00FF00, Palette.hsv(1.0 / 3, 1, 1));
        assertEquals(0x0000FF, Palette.hsv(2.0 / 3, 1, 1));
        assertEquals(0xFFFFFF, Palette.hsv(0.4, 0, 1));
    }

    @Test
    public void alphaIsClamped() {
        assertEquals(0x80123456, Palette.argb(0x123456, 0.5019));
        assertEquals(0xFF123456, Palette.argb(0x123456, 3));
        assertEquals(0x00123456, Palette.argb(0x123456, -1));
    }
}
