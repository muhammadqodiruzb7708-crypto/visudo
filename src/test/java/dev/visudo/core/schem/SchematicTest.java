package dev.visudo.core.schem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class SchematicTest {
    static byte[] nbt(Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            body(out, root);
        }
        return bytes.toByteArray();
    }

    private static int type(Object v) {
        return v instanceof Short ? 2 : v instanceof Integer ? 3 : v instanceof byte[] ? 7 : v instanceof String ? 8
            : v instanceof List ? 9 : v instanceof Map ? 10 : 12;
    }

    @SuppressWarnings("unchecked")
    private static void value(DataOutputStream out, Object v) throws IOException {
        if (v instanceof Short s) out.writeShort(s);
        else if (v instanceof Integer i) out.writeInt(i);
        else if (v instanceof byte[] b) {
            out.writeInt(b.length);
            out.write(b);
        } else if (v instanceof String s) out.writeUTF(s);
        else if (v instanceof List<?> l) {
            out.writeByte(type(l.get(0)));
            out.writeInt(l.size());
            for (Object o : l) value(out, o);
        } else if (v instanceof Map) body(out, (Map<String, Object>) v);
        else {
            long[] a = (long[]) v;
            out.writeInt(a.length);
            for (long x : a) out.writeLong(x);
        }
    }

    private static void body(DataOutputStream out, Map<String, Object> map) throws IOException {
        for (var e : map.entrySet()) {
            out.writeByte(type(e.getValue()));
            out.writeUTF(e.getKey());
            value(out, e.getValue());
        }
        out.writeByte(0);
    }

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void spongeIsReadInXzyOrder() throws IOException {
        byte[] data = nbt(map("Width", (short) 2, "Height", (short) 2, "Length", (short) 1,
            "Palette", map("minecraft:air", 0, "minecraft:stone", 1), "BlockData", new byte[] {1, 0, 0, 1}));
        var s = Schematic.load(new ByteArrayInputStream(data));
        assertEquals(List.of(new Schematic.Cell(0, 0, 0, "minecraft:stone"), new Schematic.Cell(1, 1, 0, "minecraft:stone")), s.cells());
    }

    @Test
    void litematicHandlesValuesAcrossLongsAndNegativeSize() throws IOException {
        // 5 holatli palitra = 3 bit; 22-qiymat (63..65-bitlar) ikki long orasida.
        long[] states = new long[2];
        int volume = 24;
        for (int i = 0; i < volume; i++) {
            long v = i == 21 ? 4 : 0, bit = i * 3L;
            states[(int) (bit >>> 6)] |= v << (bit & 63);
            if ((bit & 63) + 3 > 64) states[(int) (bit >>> 6) + 1] |= v >>> (64 - (bit & 63));
        }
        List<Object> palette = List.of(map("Name", "minecraft:air"), map("Name", "minecraft:stone"), map("Name", "minecraft:dirt"),
            map("Name", "minecraft:sand"), map("Name", "minecraft:oak_log", "Properties", map("axis", "x")));
        byte[] data = nbt(map("Regions", map("a", map("Position", map("x", 10, "y", 0, "z", 0),
            "Size", map("x", -24, "y", 1, "z", 1), "BlockStatePalette", palette, "BlockStates", states))));
        var s = Schematic.load(new ByteArrayInputStream(data));
        assertEquals(List.of(new Schematic.Cell(21, 0, 0, "minecraft:oak_log[axis=x]")), s.cells());
    }

    @Test
    void brokenAndHugeFilesAreRefused() throws IOException {
        assertThrows(IOException.class, () -> Schematic.load(new ByteArrayInputStream(new byte[] {1, 2, 3})));
        byte[] huge = nbt(map("Width", (short) 2000, "Height", (short) 2000, "Length", (short) 2000));
        assertThrows(IOException.class, () -> Schematic.load(new ByteArrayInputStream(huge)));
        byte[] shortData = nbt(map("Width", (short) 4, "Height", (short) 1, "Length", (short) 1,
            "Palette", map("minecraft:stone", 0), "BlockData", new byte[] {0}));
        assertThrows(IOException.class, () -> Schematic.load(new ByteArrayInputStream(shortData)));
    }
}
