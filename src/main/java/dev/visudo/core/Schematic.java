package dev.visudo.core;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Sponge {@code .schem} faylini (2 va 3-versiya) o'qiydi. Fayl - gzip ichidagi NBT daraxti.
 * {@code .litematic} hozircha qo'llanmaydi.
 */
public final class Schematic {
    private static final int MAX_BLOCKS = 4_000_000, MAX_DEPTH = 64;

    /** Qo'yiladigan bitta blok; koordinatalar sxemaning burchagidan hisoblanadi. */
    public record Block(int x, int y, int z, String state) {
    }

    public final int width, height, length;
    private final List<Block> blocks;

    private Schematic(int width, int height, int length, List<Block> blocks) {
        this.width = width;
        this.height = height;
        this.length = length;
        this.blocks = blocks;
    }

    /**
     * Qurish tartibi: pastdan yuqoriga, har qatlamda ilon izi bo'ylab (qadam kam bo'lsin). Havo bloklari kirmaydi.
     * Bu tartib tayanchsiz bloklarni va quruvchi qamalib qolishini hali tekshirmaydi.
     */
    public List<Block> buildOrder() {
        return blocks;
    }

    public static Schematic read(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw)))) {
            if (in.readByte() != 10) throw new IOException("NBT compound kutilgan edi");
            in.readUTF();
            Map<?, ?> root = (Map<?, ?>) tag(in, 10, 0);
            if (root.get("Schematic") instanceof Map<?, ?> inner) root = inner;
            Map<?, ?> holder = root.get("Blocks") instanceof Map<?, ?> v3 ? v3 : root;
            Object palette = holder.get("Palette"), data = holder.get(holder == root ? "BlockData" : "Data");
            if (!(palette instanceof Map<?, ?> p) || !(data instanceof byte[] bytes)) throw new IOException("Palette yoki blok ma'lumoti yo'q");
            return decode(size(root, "Width"), size(root, "Height"), size(root, "Length"), p, bytes);
        }
    }

    private static int size(Map<?, ?> root, String key) throws IOException {
        if (!(root.get(key) instanceof Number n)) throw new IOException(key + " yo'q");
        return n.intValue() & 0xFFFF;
    }

    private static Schematic decode(int w, int h, int l, Map<?, ?> palette, byte[] data) throws IOException {
        if ((long) w * h * l > MAX_BLOCKS) throw new IOException("sxema juda katta");
        Map<Integer, String> names = new HashMap<>();
        for (Map.Entry<?, ?> e : palette.entrySet()) names.put(((Number) e.getValue()).intValue(), (String) e.getKey());
        int[] ids = new int[w * h * l];
        int at = 0;
        for (int i = 0; i < ids.length; i++) {
            int value = 0, shift = 0, b;
            do {
                if (at >= data.length || shift > 28) throw new IOException("blok ma'lumoti buzilgan");
                b = data[at++];
                value |= (b & 0x7F) << shift;
                shift += 7;
            } while ((b & 0x80) != 0);
            ids[i] = value;
        }
        List<Block> out = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            for (int row = 0; row < l; row++) {
                for (int col = 0; col < w; col++) {
                    int x = (row & 1) == 0 ? col : w - 1 - col;
                    String state = names.get(ids[(y * l + row) * w + x]);
                    if (state == null) throw new IOException("palitrada yo'q blok raqami");
                    if (!state.equals("minecraft:air") && !state.endsWith("_air")) out.add(new Block(x, y, row, state));
                }
            }
        }
        return new Schematic(w, h, l, List.copyOf(out));
    }

    private static int length(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MAX_BLOCKS * 5) throw new IOException("noto'g'ri massiv uzunligi");
        return n;
    }

    private static Object tag(DataInputStream in, int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("NBT juda chuqur");
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: {
                byte[] bytes = new byte[length(in)];
                in.readFully(bytes);
                return bytes;
            }
            case 8: return in.readUTF();
            case 9: {
                int of = in.readByte(), n = length(in);
                List<Object> list = new ArrayList<>();
                for (int i = 0; i < n; i++) list.add(tag(in, of, depth + 1));
                return list;
            }
            case 10: {
                Map<String, Object> map = new HashMap<>();
                for (int child = in.readByte(); child != 0; child = in.readByte()) {
                    String name = in.readUTF();
                    map.put(name, tag(in, child, depth + 1));
                }
                return map;
            }
            case 11: {
                int n = length(in);
                for (int i = 0; i < n; i++) in.readInt();
                return null;
            }
            case 12: {
                int n = length(in);
                for (int i = 0; i < n; i++) in.readLong();
                return null;
            }
            default: throw new IOException("noma'lum NBT turi " + type);
        }
    }
}
