package dev.visudo.menu;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.After;
import org.junit.Test;

public class ThemeTest {
    @After
    public void back() {
        Theme.set(Theme.Look.DEFAULT);
        Theme.set(Theme.VISUDO, 0);
    }

    private static Theme of(Theme.Palette p) {
        Theme.set(p, 0);
        return Theme.at(1_000_000);
    }

    private static void readable(String name, Theme t) {
        for (int bg : new int[] {t.panelTop, t.panelBottom}) {
            assertTrue(name + " text", Theme.contrast(t.text, bg) >= 5.5);
            assertTrue(name + " dim", Theme.contrast(t.dim, bg) >= 3);
            assertTrue(name + " accent text", Theme.contrast(t.accentText, bg) >= 3);
        }
        assertTrue(name + " on accent " + Theme.contrast(t.onAccent, t.accent), Theme.contrast(t.onAccent, t.accent) >= 3);
    }

    @Test
    public void everyPaletteIsReadable() {
        Set<String> ids = new HashSet<>();
        for (Theme.Palette p : Theme.ALL) {
            assertTrue(ids.add(p.id()));
            readable(p.id(), of(p));
        }
        assertTrue(of(Theme.palette("lavanda")).light);
    }

    @Test
    public void anyCustomColoursStayReadable() {
        Random r = new Random(5);
        for (int i = 0; i < 300; i++) {
            int[] c = Theme.random(r);
            readable("random " + i, of(Theme.custom(c[0], c[1], c[2], c[3])));
        }
    }

    @Test
    public void coloursFlowFromOneThemeToAnother() {
        of(Theme.VISUDO);
        Theme.set(Theme.palette("lavanda"), 5000);
        int a = Theme.at(5000).panelTop, m = Theme.at(5210).panelTop, b = Theme.at(6000).panelTop;
        assertEquals(Theme.VISUDO.panelTop(), a);
        assertEquals(Theme.palette("lavanda").panelTop(), b);
        assertTrue((m & 255) > (a & 255) && (m & 255) < (b & 255));
    }

    @Test
    public void codeSurvivesSharing() {
        Theme.Palette p = Theme.palette("olov");
        assertArrayEquals(new int[] {p.panelTop(), p.panelBottom(), p.hi(), p.lo(), p.second()}, Theme.decode(" " + p.code().toLowerCase() + " "));
        assertNull(Theme.decode("VT1-12"));
        assertNull(Theme.decode(null));
    }

    @Test
    public void hsvIsReversible() {
        for (int c : new int[] {0xFF7468FF, 0xFF000000, 0xFFFFFFFF, 0xFF8EB69B, 0xFFC724B1}) {
            double[] h = Theme.hsv(c);
            assertEquals(c, Theme.rgb(h[0], h[1], h[2]));
        }
    }
}
