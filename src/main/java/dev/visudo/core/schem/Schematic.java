package dev.visudo.core.schem;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Sponge (.schem, v2/v3) va Litematica (.litematic) chizmalari. Havo bloklari saqlanmaydi. */
public record Schematic(List<Cell> cells) {
    public static final int MAX_BLOCKS = 200_000;
    private static final long MAX_VOLUME = 4_000_000;

    /** Bitta blok: chizmaning eng kichik burchagiga nisbatan joyi va holati, masalan "minecraft:oak_log[axis=x]". */
    public record Cell(int x, int y, int z, String state) {
    }

    public static Schematic load(InputStream in) throws IOException {
        try {
            Map<?, ?> root = Nbt.read(in);
            if (root.get("Regions") instanceof Map<?, ?> regions) return litematic(regions);
            if (root.get("Schematic") instanceof Map<?, ?> wrapped) root = wrapped;
            return sponge(root);
        } catch (ClassCastException | NullPointerException | ArrayIndexOutOfBoundsException e) {
            throw new IOException("chizma tuzilishi noto'g'ri", e);
        }
    }

    private static boolean air(String state) {
        return state.startsWith("minecraft:air") || state.startsWith("minecraft:cave_air")
            || state.startsWith("minecraft:void_air") || state.startsWith("minecraft:structure_void");
    }

    private static int number(Object o) {
        return ((Number) o).intValue();
    }

    private static long volume(long w, long h, long l) throws IOException {
        if (w <= 0 || h <= 0 || l <= 0 || w > 2048 || h > 2048 || l > 2048 || w * h * l > MAX_VOLUME) {
            throw new IOException("chizma o'lchami qabul qilinmaydi: " + w + "x" + h + "x" + l);
        }
        return w * h * l;
    }

    private static void add(List<Cell> out, int x, int y, int z, String state) throws IOException {
        if (air(state)) return;
        if (out.size() >= MAX_BLOCKS) throw new IOException("chizmada " + MAX_BLOCKS + " dan ko'p blok bor");
        out.add(new Cell(x, y, z, state));
    }

    private static Schematic sponge(Map<?, ?> root) throws IOException {
        int w = number(root.get("Width")) & 0xFFFF, h = number(root.get("Height")) & 0xFFFF, l = number(root.get("Length")) & 0xFFFF;
        long volume = volume(w, h, l);
        Map<?, ?> blocks = root.get("Blocks") instanceof Map<?, ?> b ? b : root;
        Map<?, ?> palette = (Map<?, ?>) blocks.get("Palette");
        byte[] data = (byte[]) blocks.get(blocks == root ? "BlockData" : "Data");
        String[] states = new String[palette.size()];
        for (Map.Entry<?, ?> e : palette.entrySet()) states[number(e.getValue())] = (String) e.getKey();
        List<Cell> out = new ArrayList<>();
        int at = 0;
        for (long i = 0; i < volume; i++) {
            int id = 0, shift = 0;
            byte b;
            do {
                b = data[at++];
                id |= (b & 0x7F) << shift;
                shift += 7;
            } while (b < 0 && shift < 35);
            add(out, (int) (i % w), (int) (i / ((long) w * l)), (int) (i / w % l), states[id]);
        }
        return new Schematic(out);
    }

    private static String state(Map<?, ?> entry) {
        String name = (String) entry.get("Name");
        if (!(entry.get("Properties") instanceof Map<?, ?> props) || props.isEmpty()) return name;
        Map<String, String> sorted = new TreeMap<>();
        props.forEach((k, v) -> sorted.put((String) k, (String) v));
        StringBuilder sb = new StringBuilder(name).append('[');
        sorted.forEach((k, v) -> sb.append(k).append('=').append(v).append(','));
        sb.setCharAt(sb.length() - 1, ']');
        return sb.toString();
    }

    private static Schematic litematic(Map<?, ?> regions) throws IOException {
        List<int[]> at = new ArrayList<>();
        List<String> found = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        long total = 0;
        for (Object r : regions.values()) {
            Map<?, ?> region = (Map<?, ?>) r;
            Map<?, ?> pos = (Map<?, ?>) region.get("Position"), size = (Map<?, ?>) region.get("Size");
            int sx = number(size.get("x")), sy = number(size.get("y")), sz = number(size.get("z"));
            int w = Math.abs(sx), h = Math.abs(sy), l = Math.abs(sz);
            long volume = volume(w, h, l);
            total += volume;
            if (total > MAX_VOLUME) throw new IOException("chizma juda katta");
            // Manfiy o'lcham hudud Position'dan teskari tomonga cho'zilganini bildiradi.
            int ox = number(pos.get("x")) + (sx < 0 ? sx + 1 : 0);
            int oy = number(pos.get("y")) + (sy < 0 ? sy + 1 : 0);
            int oz = number(pos.get("z")) + (sz < 0 ? sz + 1 : 0);
            minX = Math.min(minX, ox);
            minY = Math.min(minY, oy);
            minZ = Math.min(minZ, oz);
            List<?> palette = (List<?>) region.get("BlockStatePalette");
            String[] states = new String[palette.size()];
            for (int i = 0; i < states.length; i++) states[i] = state((Map<?, ?>) palette.get(i));
            long[] data = (long[]) region.get("BlockStates");
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(states.length - 1));
            long mask = (1L << bits) - 1;
            for (long i = 0; i < volume; i++) {
                // Qiymatlar zich joylangan: bittasi ikki long orasiga bo'linishi mumkin.
                long bit = i * bits;
                int word = (int) (bit >>> 6), shift = (int) (bit & 63);
                long v = data[word] >>> shift;
                if (shift + bits > 64) v |= data[word + 1] << (64 - shift);
                String s = states[(int) (v & mask)];
                if (air(s)) continue;
                if (found.size() >= MAX_BLOCKS) throw new IOException("chizmada " + MAX_BLOCKS + " dan ko'p blok bor");
                found.add(s);
                at.add(new int[] {ox + (int) (i % w), oy + (int) (i / ((long) w * l)), oz + (int) (i / w % l)});
            }
        }
        List<Cell> out = new ArrayList<>(found.size());
        for (int i = 0; i < found.size(); i++) out.add(new Cell(at.get(i)[0] - minX, at.get(i)[1] - minY, at.get(i)[2] - minZ, found.get(i)));
        return new Schematic(out);
    }
}
