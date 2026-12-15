package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import dev.visudo.core.NotePlan.Assignment;
import dev.visudo.core.NotePlan.Need;
import dev.visudo.core.NotePlan.Slot;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.TreeMap;
import org.junit.Test;

public class NotePlanTest {
    private static NbsSong demo() {
        return new NbsSong("demo", "me", 20.0, List.of(
            new NbsSong.Note(0, 0, 45), new NbsSong.Note(2, 0, 49), new NbsSong.Note(4, 0, 52), new NbsSong.Note(4, 2, 39),
            new NbsSong.Note(6, 1, 36), new NbsSong.Note(8, 0, 45)), 16);
    }

    @Test
    public void encodeThenParseGivesTheSameSong() {
        NbsSong s = demo();
        NbsSong back = NbsSong.parse(s.encode());
        assertEquals("demo", back.name);
        assertEquals("me", back.author);
        assertEquals(20.0, back.ticksPerSecond, 1e-9);
        assertEquals(6, back.notes.size());
        assertEquals(8, back.lastTick());
        assertTrue(back.notes.contains(new NbsSong.Note(4, 2, 39)));
        assertTrue(back.notes.contains(new NbsSong.Note(4, 0, 52)));
    }

    private static void u16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write(v >> 8 & 0xFF);
    }

    private static void i32(ByteArrayOutputStream o, int v) {
        u16(o, v & 0xFFFF);
        u16(o, v >>> 16);
    }

    private static void str(ByteArrayOutputStream o, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        i32(o, b.length);
        o.write(b, 0, b.length);
    }

    @Test
    public void theOldFormatWithoutVersionIsRead() {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        u16(o, 10); // song length (non zero first short = old format)
        u16(o, 1); // layers
        str(o, "old");
        str(o, "author");
        str(o, "");
        str(o, "");
        u16(o, 1000); // 10 ticks per second
        o.write(0);
        o.write(0);
        o.write(4);
        for (int i = 0; i < 5; i++) i32(o, 0);
        str(o, "");
        u16(o, 1); // first tick
        u16(o, 1);
        o.write(0);
        o.write(45);
        u16(o, 0);
        u16(o, 3); // three ticks later
        u16(o, 1);
        o.write(3);
        o.write(50);
        u16(o, 0);
        u16(o, 0);
        NbsSong s = NbsSong.parse(o.toByteArray());
        assertEquals("old", s.name);
        assertEquals(10.0, s.ticksPerSecond, 1e-9);
        assertEquals(List.of(new NbsSong.Note(0, 0, 45), new NbsSong.Note(3, 3, 50)), s.notes);
        assertEquals(10, s.vanillaInstruments);
    }

    @Test(expected = IllegalArgumentException.class)
    public void aCutOffFileIsRefused() {
        byte[] b = demo().encode();
        NbsSong.parse(java.util.Arrays.copyOf(b, b.length / 2));
    }

    @Test(expected = IllegalArgumentException.class)
    public void garbageIsRefused() {
        NbsSong.parse(new byte[] {1, 2, 3});
    }

    @Test
    public void instrumentNamesAndCustomSounds() {
        assertEquals("harp", NotePlan.instrument(0, 16));
        assertEquals("basedrum", NotePlan.instrument(2, 16));
        assertEquals("hat", NotePlan.instrument(4, 16));
        assertEquals("pling", NotePlan.instrument(15, 16));
        assertEquals("harp", NotePlan.instrument(12, 10)); // beyond the file's own count: a custom sound
        assertEquals("harp", NotePlan.instrument(40, 16));
    }

    @Test
    public void pitchFoldsIntoTheNoteBlockRange() {
        assertEquals(0, NotePlan.pitch(33));
        assertEquals(24, NotePlan.pitch(57));
        assertEquals(12, NotePlan.pitch(45));
        assertEquals(9, NotePlan.pitch(30)); // 30 + 12 = 42
        assertEquals(15, NotePlan.pitch(60)); // 60 - 12 = 48
        assertEquals(0, NotePlan.pitch(21));
        for (int k = 0; k < 128; k++) assertTrue(NotePlan.pitch(k) >= 0 && NotePlan.pitch(k) <= 24);
    }

    @Test
    public void needsAreDistinctAndMostUsedFirst() {
        List<Need> n = NotePlan.needs(demo());
        assertEquals(5, n.size());
        assertEquals(new Need("harp", 12), n.get(0)); // used twice
    }

    @Test
    public void everyNeedGetsItsOwnBlockWhenThereAreEnough() {
        List<Slot> slots = List.of(new Slot(1, "harp"), new Slot(2, "harp"), new Slot(3, "harp"), new Slot(4, "basedrum"), new Slot(5, "bass"));
        Assignment a = NotePlan.assign(NotePlan.needs(demo()), slots);
        assertTrue(a.missing().isEmpty());
        assertTrue(a.approximate().isEmpty());
        assertEquals(5, a.tuning().size());
        assertEquals(12, (int) a.tuning().get(1)); // the most used pitch gets the nearest harp block
        assertEquals(6, (int) a.tuning().get(4));
        assertEquals(3, (int) a.tuning().get(5));
        assertEquals(0, NotePlan.skipped(demo(), a));
    }

    @Test
    public void tooFewBlocksBorrowTheNearestPitchOfTheSameInstrument() {
        List<Slot> slots = List.of(new Slot(1, "harp"), new Slot(2, "harp"), new Slot(4, "basedrum"), new Slot(5, "bass"));
        Assignment a = NotePlan.assign(NotePlan.needs(demo()), slots);
        assertEquals(1, a.approximate().size());
        assertTrue(a.missing().isEmpty());
        Need borrowed = a.approximate().iterator().next();
        assertEquals("harp", borrowed.instrument());
        assertEquals(0, NotePlan.skipped(demo(), a));
    }

    @Test
    public void noBlockOfAnInstrumentMeansItsNotesAreSkipped() {
        List<Slot> slots = List.of(new Slot(1, "harp"), new Slot(2, "harp"), new Slot(3, "harp"));
        Assignment a = NotePlan.assign(NotePlan.needs(demo()), slots);
        assertEquals(2, a.missing().size());
        assertEquals(2, NotePlan.skipped(demo(), a));
        TreeMap<Integer, List<Integer>> sch = NotePlan.schedule(demo(), a, 1.0);
        assertEquals(4, sch.values().stream().mapToInt(List::size).sum());
    }

    @Test
    public void clicksWrapAround() {
        assertEquals(0, NotePlan.clicks(7, 7));
        assertEquals(5, NotePlan.clicks(2, 7));
        assertEquals(20, NotePlan.clicks(7, 2)); // 7 -> 24 -> 0 -> 2
        assertEquals(1, NotePlan.clicks(24, 0));
    }

    @Test
    public void scheduleFollowsTheTempo() {
        List<Slot> slots = List.of(new Slot(1, "harp"), new Slot(2, "harp"), new Slot(3, "harp"), new Slot(4, "basedrum"), new Slot(5, "bass"));
        Assignment a = NotePlan.assign(NotePlan.needs(demo()), slots);
        TreeMap<Integer, List<Integer>> sch = NotePlan.schedule(demo(), a, 1.0); // 20 ticks per second = one game tick each
        assertEquals(List.of(0, 2, 4, 6, 8), List.copyOf(sch.keySet()));
        assertEquals(2, sch.get(4).size()); // the chord
        TreeMap<Integer, List<Integer>> slow = NotePlan.schedule(demo(), a, 0.5);
        assertEquals(List.of(0, 4, 8, 12, 16), List.copyOf(slow.keySet()));
        NbsSong tenPerSecond = new NbsSong("x", "y", 10.0, demo().notes, 16);
        assertEquals(List.of(0, 4, 8, 12, 16), List.copyOf(NotePlan.schedule(tenPerSecond, a, 1.0).keySet()));
    }

    @Test
    public void twoNotesOfTheSameBlockInOneTickAreHitOnce() {
        NbsSong s = new NbsSong("d", "d", 80.0, List.of(new NbsSong.Note(0, 0, 45), new NbsSong.Note(1, 0, 45)), 16);
        Assignment a = NotePlan.assign(NotePlan.needs(s), List.of(new Slot(1, "harp")));
        TreeMap<Integer, List<Integer>> sch = NotePlan.schedule(s, a, 1.0); // 80 per second: song ticks 0 and 1 (0.25 game tick) both land on game tick 0
        assertEquals(1, sch.size());
        assertEquals(1, sch.firstEntry().getValue().size());
    }
}
