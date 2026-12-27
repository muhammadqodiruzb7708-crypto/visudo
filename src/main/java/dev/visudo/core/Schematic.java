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
 * Sponge {@code .schem} (2 va 3-versiya) va Litematica {@code .litematic} fayllarini o'qiydi. Ikkalasi ham gzip
 * ichidagi NBT daraxti, turi fayl nomidan emas, ichidagi kalitlardan aniqlanadi.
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
            if (root.get("Regions") instanceof Map<?, ?> regions) return litematic(regions);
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
        String[] grid = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            grid[i] = names.get(ids[i]);
            if (grid[i] == null) throw new IOException("palitrada yo'q blok raqami");
        }
        return ordered(w, h, l, grid);
    }

    /** {@code grid} da katak tartibi (y * l + z) * w + x; null - bo'sh katak. */
    private static Schematic ordered(int w, int h, int l, String[] grid) {
        List<Block> out = new ArrayList<>();
        for (int y = 0; y < h; y++) {
            for (int row = 0; row < l; row++) {
                for (int col = 0; col < w; col++) {
                    int x = (row & 1) == 0 ? col : w - 1 - col;
                    String state = grid[(y * l + row) * w + x];
                    if (state != null && !air(state)) out.add(new Block(x, y, row, state));
                }
            }
        }
        return new Schematic(w, h, l, List.copyOf(out));
    }

    private static boolean air(String state) {
        return state.equals("minecraft:air") || state.endsWith("_air") || state.equals("minecraft:structure_void");
    }

    // ---- .litematic ----

    /** Bitta bo'lak: burchagi (eng kichik koordinatalar), o'lchami va bloklari. */
    private record Region(int x, int y, int z, int w, int h, int l, String[] palette, long[] data) {
    }

    /** Fayldagi hamma bo'laklarni bitta sxemaga yig'adi; ustma-ust tushgan joyda keyingi bo'lakning bloki qoladi. */
    private static Schematic litematic(Map<?, ?> regions) throws IOException {
        List<Region> all = new ArrayList<>();
        for (Object o : regions.values()) if (o instanceof Map<?, ?> r) all.add(region(r));
        if (all.isEmpty()) throw new IOException("litematic ichida bo'lak yo'q");
        long x1 = Long.MAX_VALUE, y1 = Long.MAX_VALUE, z1 = Long.MAX_VALUE, x2 = Long.MIN_VALUE, y2 = Long.MIN_VALUE, z2 = Long.MIN_VALUE;
        for (Region r : all) {
            x1 = Math.min(x1, r.x);
            y1 = Math.min(y1, r.y);
            z1 = Math.min(z1, r.z);
            x2 = Math.max(x2, (long) r.x + r.w);
            y2 = Math.max(y2, (long) r.y + r.h);
            z2 = Math.max(z2, (long) r.z + r.l);
        }
        long w = x2 - x1, h = y2 - y1, l = z2 - z1;
        if (w > MAX_BLOCKS || h > MAX_BLOCKS || l > MAX_BLOCKS || w * h > MAX_BLOCKS || w * h * l > MAX_BLOCKS) throw new IOException("sxema juda katta");
        String[] grid = new String[(int) (w * h * l)];
        for (Region r : all) {
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(r.palette.length - 1));
            long mask = (1L << bits) - 1;
            int cells = r.w * r.h * r.l;
            if (r.data.length < ((long) cells * bits + 63) / 64) throw new IOException("blok ma'lumoti buzilgan");
            for (int i = 0; i < cells; i++) {
                long bit = (long) i * bits;
                int at = (int) (bit >>> 6), off = (int) (bit & 63);
                long v = r.data[at] >>> off;
                if (off + bits > 64) v |= r.data[at + 1] << (64 - off); // qiymat ikki long orasida bo'linishi mumkin
                int id = (int) (v & mask);
                if (id >= r.palette.length) throw new IOException("palitrada yo'q blok raqami");
                if (air(r.palette[id])) continue;
                int x = i % r.w, z = i / r.w % r.l, y = i / (r.w * r.l);
                grid[(int) (((y + r.y - y1) * l + (z + r.z - z1)) * w + (x + r.x - x1))] = r.palette[id];
            }
        }
        return ordered((int) w, (int) h, (int) l, grid);
    }

    private static int axis(Map<?, ?> r, String vector, String axis) throws IOException {
        if (r.get(vector) instanceof Map<?, ?> v && v.get(axis) instanceof Number n) return n.intValue();
        throw new IOException(vector + "." + axis + " yo'q");
    }

    private static Region region(Map<?, ?> r) throws IOException {
        int[] at = new int[3], size = new int[3];
        String[] axes = {"x", "y", "z"};
        long volume = 1;
        for (int i = 0; i < 3; i++) {
            at[i] = axis(r, "Position", axes[i]);
            int s = axis(r, "Size", axes[i]);
            if (s == 0 || Math.abs((long) s) > MAX_BLOCKS || Math.abs((long) at[i]) > 60_000_000L) throw new IOException("bo'lak o'lchami noto'g'ri");
            if (s < 0) at[i] += s + 1; // manfiy o'lcham: Position qarama-qarshi burchak
            size[i] = Math.abs(s);
            volume *= size[i];
            if (volume > MAX_BLOCKS) throw new IOException("sxema juda katta");
        }
        if (!(r.get("BlockStatePalette") instanceof List<?> list) || list.isEmpty() || !(r.get("BlockStates") instanceof long[] data)) {
            throw new IOException("Palette yoki blok ma'lumoti yo'q");
        }
        String[] palette = new String[list.size()];
        for (int i = 0; i < palette.length; i++) palette[i] = stateName(list.get(i));
        return new Region(at[0], at[1], at[2], size[0], size[1], size[2], palette, data);
    }

    /** {Name, Properties} -> {@code minecraft:oak_stairs[facing=east,half=bottom]}. */
    private static String stateName(Object entry) throws IOException {
        if (!(entry instanceof Map<?, ?> m) || !(m.get("Name") instanceof String name)) throw new IOException("palitra yozuvi noto'g'ri");
        if (!(m.get("Properties") instanceof Map<?, ?> props) || props.isEmpty()) return name;
        List<String> parts = new ArrayList<>();
        for (Map.Entry<?, ?> e : props.entrySet()) parts.add(e.getKey() + "=" + e.getValue());
        parts.sort(null);
        return name + "[" + String.join(",", parts) + "]";
    }

    // ---- NBT ----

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
                if (n > MAX_BLOCKS) throw new IOException("noto'g'ri massiv uzunligi");
                long[] longs = new long[n];
                for (int i = 0; i < n; i++) longs[i] = in.readLong();
                return longs;
            }
            default: throw new IOException("noma'lum NBT turi " + type);
        }
    }
}
