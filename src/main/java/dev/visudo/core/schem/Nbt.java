package dev.visudo.core.schem;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * GZIP bilan siqilgan NBT o'quvchi (faqat o'qish). Compound → Map, List → List, qolganlari Java turlari.
 * Buzuq yoki yomon niyatli fayl xotirani to'ldirmasligi uchun o'qiladigan hajm va chuqurlik cheklangan.
 */
final class Nbt {
    private static final long MAX_BYTES = 64L << 20;
    private static final int MAX_DEPTH = 64;
    private final DataInputStream in;
    private long budget = MAX_BYTES;

    private Nbt(DataInputStream in) {
        this.in = in;
    }

    static Map<?, ?> read(InputStream raw) throws IOException {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(raw))) {
            Nbt n = new Nbt(in);
            if (in.readByte() != 10) throw new IOException("NBT compound emas");
            in.readUTF();
            return (Map<?, ?>) n.value(10, 0);
        }
    }

    private void spend(long bytes) throws IOException {
        budget -= bytes;
        if (bytes < 0 || budget < 0) throw new IOException("NBT fayl juda katta yoki buzuq");
    }

    private Object value(int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IOException("NBT juda chuqur");
        spend(8);
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7: {
                int n = in.readInt();
                spend(n);
                byte[] b = new byte[n];
                in.readFully(b);
                return b;
            }
            case 8: {
                String s = in.readUTF();
                spend(s.length() * 2L);
                return s;
            }
            case 9: {
                int item = in.readByte(), n = in.readInt();
                spend(n * (long) 8);
                List<Object> list = new ArrayList<>();
                for (int i = 0; i < n; i++) list.add(value(item, depth + 1));
                return list;
            }
            case 10: {
                Map<String, Object> map = new LinkedHashMap<>();
                for (int t = in.readByte(); t != 0; t = in.readByte()) {
                    String key = in.readUTF();
                    map.put(key, value(t, depth + 1));
                }
                return map;
            }
            case 11: {
                int n = in.readInt();
                spend(n * 4L);
                int[] a = new int[n];
                for (int i = 0; i < n; i++) a[i] = in.readInt();
                return a;
            }
            case 12: {
                int n = in.readInt();
                spend(n * 8L);
                long[] a = new long[n];
                for (int i = 0; i < n; i++) a[i] = in.readLong();
                return a;
            }
            default:
                throw new IOException("noma'lum NBT turi " + type);
        }
    }
}
