package dev.visudo.core;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import org.junit.Test;

public class SchematicTest {
    private static void named(DataOutputStream o, int type, String name) throws IOException {
        o.writeByte(type);
        o.writeUTF(name);
    }

    /** 2x2x1 sxema (Sponge v2): pastda tosh va havo, yuqorida ikkita taxta. */
    private static byte[] sample(byte[] data) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(bytes))) {
            named(o, 10, "Schematic");
            String[] sizes = {"Width", "Height", "Length"};
            int[] values = {2, 2, 1};
            for (int i = 0; i < 3; i++) {
                named(o, 2, sizes[i]);
                o.writeShort(values[i]);
            }
            named(o, 10, "Palette");
            String[] names = {"minecraft:air", "minecraft:stone", "minecraft:oak_planks"};
            for (int i = 0; i < names.length; i++) {
                named(o, 3, names[i]);
                o.writeInt(i);
            }
            o.writeByte(0);
            named(o, 7, "BlockData");
            o.writeInt(data.length);
            o.write(data);
            o.writeByte(0);
        }
        return bytes.toByteArray();
    }

    @Test
    public void readsBlocksBottomUpWithoutAir() throws IOException {
        Schematic s = Schematic.read(new ByteArrayInputStream(sample(new byte[] {1, 0, 2, 2})));
        assertEquals(List.of(new Schematic.Block(0, 0, 0, "minecraft:stone"),
            new Schematic.Block(0, 1, 0, "minecraft:oak_planks"),
            new Schematic.Block(1, 1, 0, "minecraft:oak_planks")), s.buildOrder());
    }

    @Test(expected = IOException.class)
    public void truncatedDataIsRefused() throws IOException {
        Schematic.read(new ByteArrayInputStream(sample(new byte[] {1, 0})));
    }
}
