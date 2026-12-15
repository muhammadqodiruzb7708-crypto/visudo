package dev.visudo.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * A song in the Open Note Block Studio (.nbs) format: notes with a time, an instrument number and a key. Only what a
 * note block player needs is read (the notes and the speed); layers, volumes and loop data are skipped. Old files
 * (before version 1) and new ones (versions 1 to 5) are understood. Bad data throws {@link IllegalArgumentException}.
 */
public final class NbsSong {
    /** One note: at song tick {@code tick}, played with NBS instrument {@code instrument}, key {@code key} (33 to 57 fits a note block). */
    public record Note(int tick, int instrument, int key) {
    }

    public final String name, author;
    public final double ticksPerSecond;
    public final List<Note> notes;
    /** How many instruments the file counts as built in; higher numbers are custom sounds a note block cannot make. */
    public final int vanillaInstruments;

    public NbsSong(String name, String author, double ticksPerSecond, List<Note> notes, int vanillaInstruments) {
        this.name = name;
        this.author = author;
        this.ticksPerSecond = ticksPerSecond > 0 ? ticksPerSecond : 10.0;
        this.notes = List.copyOf(notes);
        this.vanillaInstruments = vanillaInstruments;
    }

    /** The tick of the last note (0 for an empty song). */
    public int lastTick() {
        int t = 0;
        for (Note n : notes) t = Math.max(t, n.tick());
        return t;
    }

    /** Length in seconds. */
    public double seconds() {
        return lastTick() / ticksPerSecond;
    }

    private static final class In {
        final byte[] d;
        int p;

        In(byte[] d) {
            this.d = d;
        }

        int u8() {
            if (p >= d.length) throw new IllegalArgumentException("NBS fayl tugab qoldi (buzilgan)");
            return d[p++] & 0xFF;
        }

        int u16() {
            return u8() | (u8() << 8);
        }

        int i32() {
            return u8() | (u8() << 8) | (u8() << 16) | (u8() << 24);
        }

        String str() {
            int n = i32();
            if (n < 0 || n > d.length - p) throw new IllegalArgumentException("NBS matn uzunligi noto'g'ri");
            String s = new String(d, p, n, StandardCharsets.UTF_8);
            p += n;
            return s;
        }
    }

    public static NbsSong parse(byte[] data) {
        In in = new In(data);
        int first = in.u16();
        int version = 0, vanilla = 10;
        if (first == 0) {
            version = in.u8();
            vanilla = in.u8();
            if (version >= 3) in.u16(); // song length
        }
        if (version > 5) throw new IllegalArgumentException("NBS versiyasi " + version + " qo'llab-quvvatlanmaydi");
        in.u16(); // layer count
        String name = in.str();
        String author = in.str();
        in.str(); // original author
        in.str(); // description
        int tempo = in.u16();
        in.u8(); // auto-save
        in.u8(); // auto-save minutes
        in.u8(); // time signature
        for (int i = 0; i < 5; i++) in.i32(); // minutes spent, left clicks, right clicks, blocks added, blocks removed
        in.str(); // imported file name
        if (version >= 4) {
            in.u8(); // loop on/off
            in.u8(); // max loop count
            in.u16(); // loop start
        }
        List<Note> notes = new ArrayList<>();
        int tick = -1;
        while (true) {
            int jump = in.u16();
            if (jump == 0) break;
            tick += jump;
            while (true) {
                int layerJump = in.u16();
                if (layerJump == 0) break;
                int instrument = in.u8();
                int key = in.u8();
                if (version >= 4) {
                    in.u8(); // velocity
                    in.u8(); // panning
                    in.u16(); // fine pitch
                }
                notes.add(new Note(tick, instrument, key));
            }
        }
        return new NbsSong(name, author, tempo / 100.0, notes, vanilla);
    }

    /** Writes the song as a version 5 file (used by tests and to save small songs). */
    public byte[] encode() {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        u16(o, 0);
        o.write(5);
        o.write(16);
        u16(o, lastTick() + 1);
        u16(o, 1);
        str(o, name);
        str(o, author);
        str(o, "");
        str(o, "");
        u16(o, (int) Math.round(ticksPerSecond * 100));
        o.write(0);
        o.write(10);
        o.write(4);
        for (int i = 0; i < 5; i++) i32(o, 0);
        str(o, "");
        o.write(0);
        o.write(0);
        u16(o, 0);
        List<Note> sorted = new ArrayList<>(notes);
        sorted.sort(java.util.Comparator.comparingInt(Note::tick));
        int tick = -1, i = 0;
        while (i < sorted.size()) {
            int t = sorted.get(i).tick();
            u16(o, t - tick);
            tick = t;
            int layer = -1;
            while (i < sorted.size() && sorted.get(i).tick() == t) {
                Note n = sorted.get(i++);
                layer++;
                u16(o, 1); // each note of a chord sits one layer further
                o.write(n.instrument());
                o.write(n.key());
                o.write(100);
                o.write(100);
                u16(o, 0);
            }
            u16(o, 0);
        }
        u16(o, 0);
        return o.toByteArray();
    }

    private static void u16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xFF);
        o.write((v >> 8) & 0xFF);
    }

    private static void i32(ByteArrayOutputStream o, int v) {
        u16(o, v & 0xFFFF);
        u16(o, (v >>> 16) & 0xFFFF);
    }

    private static void str(ByteArrayOutputStream o, String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        i32(o, b.length);
        o.write(b, 0, b.length);
    }
}
