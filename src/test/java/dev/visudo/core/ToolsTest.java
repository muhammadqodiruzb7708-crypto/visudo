package dev.visudo.core;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

/** The pure logic behind the world modules: choices, ores, bearings, waypoints, veins, corners. */
public class ToolsTest {
    @Test
    public void choiceCyclesAndWraps() {
        ChoiceSetting c = new ChoiceSetting("t", "d", "b", "a", "b", "c");
        assertEquals(1, c.index());
        c.cycle(1);
        assertEquals("c", c.get());
        c.cycle(1);
        assertEquals("a", c.get());
        c.cycle(-1);
        assertEquals("c", c.get());
    }

    @Test
    public void choiceParsesAndRejects() {
        ChoiceSetting c = new ChoiceSetting("t", "d", "a", "a", "Ma'dan");
        assertTrue(c.parse("ma'dan"));
        assertEquals("Ma'dan", c.get());
        assertFalse(c.parse("zzz"));
        assertEquals("Ma'dan", c.get());
        assertFalse(c.fromJson(new com.google.gson.JsonPrimitive(5)));
        assertTrue(c.fromJson(new com.google.gson.JsonPrimitive("a")));
        assertEquals("a", c.get());
    }

    @Test(expected = IllegalArgumentException.class)
    public void choiceNeedsDefaultInList() {
        new ChoiceSetting("t", "d", "x", "a", "b");
    }

    @Test
    public void oresAreRecognised() {
        assertEquals(OreCatalog.Kind.DIAMOND, OreCatalog.ofBlock("deepslate_diamond_ore"));
        assertEquals(OreCatalog.Kind.QUARTZ, OreCatalog.ofBlock("nether_quartz_ore"));
        assertEquals(OreCatalog.Kind.GOLD, OreCatalog.ofBlock("nether_gold_ore"));
        assertEquals(OreCatalog.Kind.DEBRIS, OreCatalog.ofBlock("ancient_debris"));
        assertEquals(OreCatalog.Kind.COPPER, OreCatalog.ofBlock("copper_ore"));
        assertNull(OreCatalog.ofBlock("stone"));
        assertNull(OreCatalog.ofBlock("diamond_block"));
        assertNull(OreCatalog.ofBlock("raw_iron_block"));
        assertNull(OreCatalog.ofBlock(null));
    }

    @Test
    public void everyKindHasUniqueIdAndOpaqueColour() {
        Set<String> ids = new HashSet<>();
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) {
            assertTrue("duplicate " + k.id, ids.add(k.id));
            assertEquals(0xFF, k.color >>> 24);
        }
    }

    @Test
    public void logsAreRecognised() {
        assertTrue(OreCatalog.isLog("oak_log"));
        assertTrue(OreCatalog.isLog("crimson_stem"));
        assertFalse(OreCatalog.isLog("stripped_oak_log"));
        assertFalse(OreCatalog.isLog("oak_planks"));
    }

    @Test
    public void bearingFollowsMinecraftYaw() {
        assertEquals(0, Bearing.yawTo(0, 5), 1e-9);      // south
        assertEquals(-90, Bearing.yawTo(5, 0), 1e-9);    // east
        assertEquals(90, Bearing.yawTo(-5, 0), 1e-9);    // west
        assertEquals(180, Math.abs(Bearing.yawTo(0, -5)), 1e-9); // north
    }

    @Test
    public void relativeAngleWrapsTheShortWay() {
        assertEquals(20, Bearing.relative(170, 150), 1e-9);
        assertEquals(-20, Bearing.relative(-170, -150), 1e-9);
        assertEquals(20, Bearing.relative(-170, 170), 1e-9);
        assertEquals(-20, Bearing.relative(170, -170), 1e-9);
        assertTrue(Bearing.wrap(540) >= -180 && Bearing.wrap(540) < 180);
    }

    @Test
    public void sidesAndCardinals() {
        assertEquals("oldinda", Bearing.side(0));
        assertEquals("o'ngda", Bearing.side(90));
        assertEquals("chapda", Bearing.side(-90));
        assertEquals("orqada", Bearing.side(180));
        assertEquals("J", Bearing.cardinal(0));
        assertEquals("G'", Bearing.cardinal(90));
        assertEquals("SH", Bearing.cardinal(180));
        assertEquals("SQ", Bearing.cardinal(-90));
        assertEquals("Shimol", Bearing.cardinalName(-180));
    }

    @Test
    public void describeMentionsDistanceSideAndHeight() {
        // player looks south (yaw 0); the target is 12 blocks east (to the player's left) and 5 below
        String s = Bearing.describe(12, -5, 0, 0);
        assertTrue(s, s.startsWith("13 m"));
        assertTrue(s, s.contains("chapda"));
        assertTrue(s, s.contains("5 pastda"));
        assertEquals("1 m", Bearing.describe(0, 1, 0, 0));
    }

    @Test
    public void waypointNamesAreChecked() {
        assertTrue(Waypoints.validName("uy-1"));
        assertTrue(Waypoints.validName("ШАХТА"));
        assertFalse(Waypoints.validName(""));
        assertFalse(Waypoints.validName("a b"));
        assertFalse(Waypoints.validName("x'y"));
        assertFalse(Waypoints.validName("a".repeat(25)));
        assertFalse(Waypoints.validName(null));
    }

    @Test
    public void waypointAddReplaceRemove() {
        Waypoints w = new Waypoints();
        assertTrue(w.add("uy", 1, 2, 3, "overworld"));
        assertTrue(w.add("UY", 4, 5, 6, "overworld"));
        assertEquals(1, w.size());
        assertEquals(4, w.get("uy").x());
        assertFalse(w.add("bad name", 0, 0, 0, "overworld"));
        assertFalse(w.add("x", 0, 0, 0, ""));
        assertTrue(w.remove("Uy"));
        assertFalse(w.remove("uy"));
    }

    @Test
    public void waypointListIsCapped() {
        Waypoints w = new Waypoints();
        for (int i = 0; i < Waypoints.MAX; i++) assertTrue(w.add("p" + i, i, 0, 0, "overworld"));
        assertFalse(w.add("one-too-many", 0, 0, 0, "overworld"));
        assertTrue("an existing name can still be moved", w.add("p5", 9, 9, 9, "overworld"));
        assertEquals(Waypoints.MAX, w.size());
    }

    @Test
    public void waypointsInADimensionAreNearestFirst() {
        Waypoints w = new Waypoints();
        w.add("far", 100, 0, 0, "overworld");
        w.add("near", 5, 0, 5, "overworld");
        w.add("other", 1, 0, 1, "nether");
        List<Waypoints.Point> list = w.inDimension("overworld", 0, 0);
        assertEquals(2, list.size());
        assertEquals("near", list.get(0).name());
    }

    @Test
    public void waypointFileRoundTripAndBrokenFile() throws Exception {
        Path dir = Files.createTempDirectory("visudo-wp");
        Path f = dir.resolve("sub").resolve("w.json");
        Waypoints a = new Waypoints();
        a.add("uy", 10, 64, -20, "overworld");
        a.add("portal", 1, 2, 3, "nether");
        a.save(f);
        Waypoints b = new Waypoints();
        assertTrue(b.load(f));
        assertEquals(2, b.size());
        assertEquals(-20, b.get("uy").z());
        assertEquals("nether", b.get("portal").dim());
        Files.writeString(f, "{ not json");
        Waypoints c = new Waypoints();
        assertFalse(c.load(f));
        assertTrue(Files.exists(dir.resolve("sub").resolve("w.json.broken")));
        assertFalse(c.load(dir.resolve("missing.json")));
    }

    @Test
    public void waypointFileSkipsBadEntries() throws Exception {
        Path f = Files.createTempFile("visudo-wp", ".json");
        Files.writeString(f, "{\"version\":1,\"points\":[{\"name\":\"ok\",\"x\":1,\"y\":2,\"z\":3,\"dim\":\"end\"},{\"name\":\"bad name\",\"x\":1,\"y\":2,\"z\":3,\"dim\":\"end\"},{\"x\":1}]}");
        Waypoints w = new Waypoints();
        assertTrue(w.load(f));
        assertEquals(1, w.size());
    }

    @Test
    public void veinFindsTouchingBlocksIncludingCorners() {
        Set<String> blocks = new HashSet<>(Set.of("1,0,0", "2,1,0", "3,1,1", "9,9,9"));
        List<int[]> v = Vein.find(0, 0, 0, (x, y, z) -> blocks.contains(x + "," + y + "," + z), 50, 8);
        assertEquals(3, v.size());
        assertArrayEquals(new int[] {1, 0, 0}, v.get(0));
    }

    @Test
    public void veinRespectsMaxAndRange() {
        List<int[]> all = Vein.find(0, 0, 0, (x, y, z) -> y == 0 && z == 0 && x > 0, 4, 100);
        assertEquals(4, all.size());
        List<int[]> near = Vein.find(0, 0, 0, (x, y, z) -> y == 0 && z == 0 && x > 0, 50, 3);
        assertEquals(3, near.size());
        assertTrue(Vein.find(0, 0, 0, (x, y, z) -> true, 0, 5).isEmpty());
    }

    @Test
    public void veinNeverReturnsTheStartOrRepeats() {
        List<int[]> v = Vein.find(5, 5, 5, (x, y, z) -> true, 26, 5);
        Set<String> seen = new HashSet<>();
        for (int[] p : v) {
            assertFalse(p[0] == 5 && p[1] == 5 && p[2] == 5);
            assertTrue(seen.add(p[0] + "," + p[1] + "," + p[2]));
        }
        assertEquals(26, v.size());
    }

    @Test
    public void veinWorksWithNegativeCoordinates() {
        List<int[]> v = Vein.find(-1, -64, -1, (x, y, z) -> x == -2 && y == -64 && z == -1, 5, 5);
        assertEquals(1, v.size());
    }

    @Test
    public void cornersPlaceCardsAndStackThem() {
        assertArrayEquals(new int[] {6, 6}, Corners.place(Corners.TOP_LEFT, 1000, 500, 100, 50, 6, 0));
        assertArrayEquals(new int[] {894, 6}, Corners.place(Corners.TOP_RIGHT, 1000, 500, 100, 50, 6, 0));
        assertArrayEquals(new int[] {6, 444}, Corners.place(Corners.BOTTOM_LEFT, 1000, 500, 100, 50, 6, 0));
        assertArrayEquals(new int[] {894, 394}, Corners.place(Corners.BOTTOM_RIGHT, 1000, 500, 100, 50, 6, 50));
        assertArrayEquals(new int[] {6, 56}, Corners.place(Corners.TOP_LEFT, 1000, 500, 100, 50, 6, 50));
        assertEquals(0, Corners.index("unknown"));
        assertEquals(3, Corners.index(Corners.BOTTOM_RIGHT));
    }

    @Test
    public void cornersNeverGoOffScreen() {
        int[] at = Corners.place(Corners.TOP_RIGHT, 100, 100, 300, 300, 6, 0);
        assertEquals(0, at[0]);
    }
}
