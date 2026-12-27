package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;

public class LitematicTest {
    /** Bitta bo'lak: Position, Size, palitra ("nom" yoki "nom|kalit=qiymat") va har katak uchun palitra raqami. */
    private record Region(int[] at, int[] size, String[] palette, int[] ids) {
    }

    private static void named(DataOutputStream o, int type, String name) throws IOException {
        o.writeByte(type);
        o.writeUTF(name);
    }

    private static void vector(DataOutputStream o, String name, int[] v) throws IOException {
        named(o, 10, name);
        for (int i = 0; i < 3; i++) {
            named(o, 3, "xyz".substring(i, i + 1));
            o.writeInt(v[i]);
        }
        o.writeByte(0);
    }

    /** Litematica'ning o'zi kabi zich joylaydi: qiymat ikki long orasida bo'linishi mumkin. */
    private static long[] pack(int[] ids, int bits) {
        long[] out = new long[(ids.length * bits + 63) / 64];
        for (int i = 0; i < ids.length; i++) {
            for (int b = 0; b < bits; b++) {
                int at = i * bits + b;
                if ((ids[i] >> b & 1) != 0) out[at / 64] |= 1L << (at % 64);
            }
        }
        return out;
    }

    private static Schematic read(Region... regions) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(bytes))) {
            named(o, 10, "");
            named(o, 3, "Version");
            o.writeInt(7);
            named(o, 10, "Regions");
            for (int n = 0; n < regions.length; n++) {
                Region r = regions[n];
                named(o, 10, "r" + n);
                vector(o, "Position", r.at);
                vector(o, "Size", r.size);
                named(o, 9, "BlockStatePalette");
                o.writeByte(10);
                o.writeInt(r.palette.length);
                for (String p : r.palette) {
                    String[] f = p.split("\\|");
                    named(o, 8, "Name");
                    o.writeUTF(f[0]);
                    if (f.length > 1) {
                        named(o, 10, "Properties");
                        for (String kv : f[1].split(",")) {
                            named(o, 8, kv.substring(0, kv.indexOf('=')));
                            o.writeUTF(kv.substring(kv.indexOf('=') + 1));
                        }
                        o.writeByte(0);
                    }
                    o.writeByte(0);
                }
                long[] data = pack(r.ids, Math.max(2, 32 - Integer.numberOfLeadingZeros(r.palette.length - 1)));
                named(o, 12, "BlockStates");
                o.writeInt(data.length);
                for (long v : data) o.writeLong(v);
                o.writeByte(0);
            }
            o.writeByte(0);
            o.writeByte(0);
        }
        return Schematic.read(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static Schematic.Block block(int x, int y, int z, String state) {
        return new Schematic.Block(x, y, z, state);
    }

    @Test
    public void readsStatesWithProperties() throws IOException {
        Schematic s = read(new Region(new int[] {5, 6, 7}, new int[] {2, 2, 1},
            new String[] {"minecraft:air", "minecraft:stone", "minecraft:oak_stairs|half=bottom,facing=east"}, new int[] {1, 2, 0, 1}));
        assertEquals(2, s.width);
        assertEquals(2, s.height);
        assertEquals(1, s.length);
        assertEquals(List.of(block(0, 0, 0, "minecraft:stone"), block(1, 0, 0, "minecraft:oak_stairs[facing=east,half=bottom]"),
            block(1, 1, 0, "minecraft:stone")), s.buildOrder());
    }

    @Test
    public void readsValuesSplitBetweenTwoLongs() throws IOException {
        // 17 xil blok: 5 bit, 13-qiymat (60..64-bitlar) ikki long orasida
        String[] palette = new String[17];
        palette[0] = "minecraft:air";
        for (int i = 1; i < 17; i++) palette[i] = "test:b" + i;
        int[] ids = new int[40];
        List<Schematic.Block> want = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            ids[i] = i * 7 % 17;
            if (ids[i] != 0) want.add(block(i, 0, 0, palette[ids[i]]));
        }
        assertEquals(want, read(new Region(new int[3], new int[] {40, 1, 1}, palette, ids)).buildOrder());
    }

    @Test
    public void negativeSizeMeansTheOppositeCorner() throws IOException {
        String[] p = {"minecraft:air", "minecraft:stone", "minecraft:dirt"};
        // birinchi bo'lak x = -1..0, ikkinchisi x = 1
        Schematic s = read(new Region(new int[] {0, 0, 0}, new int[] {-2, 1, 1}, p, new int[] {1, 2}),
            new Region(new int[] {1, 1, 0}, new int[] {1, 1, 1}, p, new int[] {1}));
        assertEquals(3, s.width);
        assertEquals(2, s.height);
        assertEquals(List.of(block(0, 0, 0, "minecraft:stone"), block(1, 0, 0, "minecraft:dirt"), block(2, 1, 0, "minecraft:stone")), s.buildOrder());
    }

    @Test
    public void refusesBrokenRegions() {
        String[] p = {"minecraft:air", "minecraft:stone"};
        Region[] bad = {
            new Region(new int[3], new int[] {200, 1, 1}, p, new int[] {1}), // ma'lumot kam
            new Region(new int[3], new int[] {2, 1, 1}, p, new int[] {1, 3}), // palitrada yo'q raqam
            new Region(new int[3], new int[] {0, 1, 1}, p, new int[] {1}),
            new Region(new int[3], new int[] {Integer.MIN_VALUE, 9999, 9999}, p, new int[] {1}),
        };
        for (Region r : bad) {
            try {
                read(r);
            } catch (IOException e) {
                assertTrue(e.getMessage().length() > 5);
                continue;
            }
            throw new AssertionError("buzilgan bo'lak qabul qilindi: " + java.util.Arrays.toString(r.size));
        }
    }
}
