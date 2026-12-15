package dev.visudo.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Works out how a song is played on note blocks: which instrument and pitch every note needs, which block plays which
 * (a block can hold one pitch at a time), how many clicks tuning takes, and at which game tick each block is hit.
 */
public final class NotePlan {
    /** The game's name of each NBS instrument number 0 to 15. */
    public static final String[] INSTRUMENTS = {"harp", "bass", "basedrum", "snare", "hat", "guitar", "flute", "bell", "chime",
        "xylophone", "iron_xylophone", "cow_bell", "didgeridoo", "bit", "banjo", "pling"};

    /** A note block holds 25 pitches (0 to 24). */
    public static final int PITCHES = 25;

    private NotePlan() {
    }

    /** The note block instrument for an NBS instrument number, or "harp" when the file uses a custom sound. */
    public static String instrument(int nbs, int vanillaCount) {
        if (nbs < 0 || nbs >= INSTRUMENTS.length || nbs >= vanillaCount) return INSTRUMENTS[0];
        return INSTRUMENTS[nbs];
    }

    /** The note block pitch (0 to 24) of an NBS key; keys outside 33 to 57 move by whole octaves into range. */
    public static int pitch(int key) {
        int k = key;
        while (k < 33) k += 12;
        while (k > 57) k -= 12;
        return k - 33;
    }

    /** What a note needs from a block. */
    public record Need(String instrument, int pitch) {
    }

    /** Each different need of the song, the most used first (ties keep the order of first appearance). */
    public static List<Need> needs(NbsSong song) {
        Map<Need, Integer> uses = new LinkedHashMap<>();
        for (NbsSong.Note n : song.notes) {
            Need need = new Need(instrument(n.instrument(), song.vanillaInstruments), pitch(n.key()));
            uses.merge(need, 1, Integer::sum);
        }
        List<Need> out = new ArrayList<>(uses.keySet());
        out.sort((a, b) -> Integer.compare(uses.get(b), uses.get(a)));
        return out;
    }

    /** A note block that can be used: an id the caller understands and its instrument. */
    public record Slot(int id, String instrument) {
    }

    /**
     * Which block plays which need. {@code slotOf} gives the block for every need that could be served; a need without
     * a block of its own borrows the block of the nearest pitch of the same instrument ({@code approximate}); with no
     * block of that instrument at all it is {@code missing}. {@code tuning} is the pitch each used block must be set to.
     */
    public record Assignment(Map<Need, Integer> slotOf, Map<Integer, Integer> tuning, Set<Need> approximate, Set<Need> missing) {
    }

    /** {@code slots} should come nearest first: the nearest block of an instrument is used first. */
    public static Assignment assign(List<Need> needs, List<Slot> slots) {
        Map<Need, Integer> slotOf = new LinkedHashMap<>();
        Map<Integer, Integer> tuning = new LinkedHashMap<>();
        Set<Integer> used = new HashSet<>();
        Set<Need> approx = new HashSet<>();
        Set<Need> missing = new HashSet<>();
        List<Need> unserved = new ArrayList<>();
        for (Need need : needs) {
            Slot pick = null;
            for (Slot s : slots) {
                if (s.instrument().equals(need.instrument()) && !used.contains(s.id())) {
                    pick = s;
                    break;
                }
            }
            if (pick == null) {
                unserved.add(need);
                continue;
            }
            used.add(pick.id());
            slotOf.put(need, pick.id());
            tuning.put(pick.id(), need.pitch());
        }
        for (Need need : unserved) {
            Need best = null;
            for (Need other : slotOf.keySet()) {
                if (!other.instrument().equals(need.instrument()) || approx.contains(other)) continue;
                if (best == null || Math.abs(other.pitch() - need.pitch()) < Math.abs(best.pitch() - need.pitch())) best = other;
            }
            if (best == null) {
                missing.add(need);
            } else {
                slotOf.put(need, slotOf.get(best));
                approx.add(need);
            }
        }
        return new Assignment(slotOf, tuning, approx, missing);
    }

    /** Right clicks needed to turn a block from pitch {@code current} to {@code target} (each click goes one up, 24 wraps to 0). */
    public static int clicks(int current, int target) {
        return Math.floorMod(target - current, PITCHES);
    }

    /** The game tick of a song tick at a given play speed (1.0 = as written). */
    public static int gameTick(int songTick, double ticksPerSecond, double speed) {
        return (int) Math.round(songTick * 20.0 / (ticksPerSecond * speed));
    }

    /** Game tick to the blocks to hit then (every block once per tick). Notes with no block are left out. */
    public static TreeMap<Integer, List<Integer>> schedule(NbsSong song, Assignment a, double speed) {
        TreeMap<Integer, List<Integer>> out = new TreeMap<>();
        for (NbsSong.Note n : song.notes) {
            Need need = new Need(instrument(n.instrument(), song.vanillaInstruments), pitch(n.key()));
            Integer slot = a.slotOf().get(need);
            if (slot == null) continue;
            List<Integer> at = out.computeIfAbsent(gameTick(n.tick(), song.ticksPerSecond, speed), k -> new ArrayList<>());
            if (!at.contains(slot)) at.add(slot);
        }
        return out;
    }

    /** How many notes cannot be played at all (their instrument has no block). */
    public static int skipped(NbsSong song, Assignment a) {
        int n = 0;
        for (NbsSong.Note note : song.notes) {
            if (!a.slotOf().containsKey(new Need(instrument(note.instrument(), song.vanillaInstruments), pitch(note.key())))) n++;
        }
        return n;
    }
}
