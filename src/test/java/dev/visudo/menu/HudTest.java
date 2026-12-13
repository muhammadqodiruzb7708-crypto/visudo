package dev.visudo.menu;

import static org.junit.Assert.*;

import java.util.List;
import org.junit.Test;

/** Cards and the compass draw something sensible onto a canvas, without the game. */
public class HudTest {
    private static CanvasGfx gfx(Canvas c, double unit) {
        CanvasGfx.Text text = new CanvasGfx.Text() {
            @Override
            public double width(String s, double px, boolean bold) {
                return s.length() * px * 0.55;
            }

            @Override
            public CanvasGfx.Mask mask(String s, double px, boolean bold) {
                return null;
            }
        };
        return new CanvasGfx(c, text, null, unit);
    }

    @Test
    public void cardIsAsWideAsItsLongestRow() {
        Canvas c = new Canvas();
        c.begin(10, 10);
        CanvasGfx g = gfx(c, 1);
        double[] small = HudCard.measure(g, "A", List.of(new HudCard.Row("a", "b", 0)));
        double[] big = HudCard.measure(g, "A", List.of(new HudCard.Row("a", "b", 0), new HudCard.Row("long label here", "long value here", 0)));
        assertTrue(big[0] > small[0]);
        assertTrue(big[1] > small[1]);
        assertTrue(small[0] >= 120);
    }

    @Test
    public void cardDrawsInsideItsOwnSize() {
        List<HudCard.Row> rows = List.of(new HudCard.Row("XYZ", "10  64  -3", 0), new HudCard.Row("Qarash", "Janub", 0xFF00FF00));
        Canvas c = new Canvas();
        c.begin(400, 300);
        CanvasGfx g = gfx(c, 2);
        double[] size = HudCard.measure(g, "Joylashuv", rows);
        HudCard.draw(g, 0, 0, size, "Joylashuv", rows);
        g.flush();
        int[] d = c.dirty();
        assertNotNull(d);
        assertTrue("card fits its measured width", d[2] <= Math.ceil(size[0] * 2) + 2);
        assertTrue("card fits its measured height", d[3] <= Math.ceil(size[1] * 2) + 2);
        assertTrue(d[2] > 100 && d[3] > 60);
    }

    @Test
    public void compassDrawsAndMarkersOutsideTheViewStayOnTheEdge() {
        Canvas c = new Canvas();
        c.begin(900, 120);
        CanvasGfx g = gfx(c, 1);
        List<CompassBar.Marker> markers = List.of(new CompassBar.Marker(0, "Uy", 0xFFFFC857), new CompassBar.Marker(170, "Orqada", 0xFF5AF0F0), new CompassBar.Marker(-170, "Chapda", 0xFF5AF0F0));
        CompassBar.draw(g, 10, 10, 500, 37, markers);
        g.flush();
        int[] d = c.dirty();
        assertNotNull(d);
        assertTrue("nothing is drawn outside the bar and its shadow", d[0] >= 0 && d[2] <= 540 && d[3] <= 90);
    }

    @Test
    public void compassWithNoMarkersStillDraws() {
        Canvas c = new Canvas();
        c.begin(600, 100);
        CanvasGfx g = gfx(c, 1);
        CompassBar.draw(g, 10, 10, 400, -123, List.of());
        g.flush();
        assertNotNull(c.dirty());
    }

    @Test
    public void badgeDrawsWithTheFallbackMarkWhenThereIsNoLogoPicture() {
        Canvas c = new Canvas();
        c.begin(300, 100);
        CanvasGfx g = gfx(c, 2);
        double[] size = HudCard.measureBadge(g, "visudo");
        assertEquals(28, size[1], 0);
        assertTrue(size[0] > 60);
        HudCard.drawBadge(g, 0, 0, size, "visudo");
        g.flush();
        int[] d = c.dirty();
        assertNotNull(d);
        assertTrue(d[2] <= Math.ceil(size[0] * 2) + 2 && d[3] <= Math.ceil(size[1] * 2) + 2);
    }
}
