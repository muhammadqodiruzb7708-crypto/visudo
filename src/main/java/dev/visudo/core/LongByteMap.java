package dev.visudo.core;

import java.util.Arrays;

/**
 * A map from a long to a small non-negative byte, on plain arrays (no boxing). It is made for caching what the world
 * looks like at a block position. A value is 0 to 127; {@link #ABSENT} comes back for a key that was never stored.
 */
public final class LongByteMap {
    public static final byte ABSENT = -1;

    private long[] keys;
    private byte[] vals;
    private int size;

    public LongByteMap() {
        this(256);
    }

    /** @param capacity the number of entries to make room for before the first growth */
    public LongByteMap(int capacity) {
        int n = 16;
        while (n < capacity * 2) n <<= 1;
        keys = new long[n];
        vals = new byte[n];
        Arrays.fill(vals, ABSENT);
    }

    public int size() {
        return size;
    }

    private static int slot(long k, int mask) {
        long h = k * 0x9E3779B97F4A7C15L;
        return (int) (h >>> 40) & mask;
    }

    public byte get(long key) {
        int mask = keys.length - 1;
        for (int i = slot(key, mask); vals[i] != ABSENT; i = (i + 1) & mask) {
            if (keys[i] == key) return vals[i];
        }
        return ABSENT;
    }

    public void put(long key, byte value) {
        if (value < 0) throw new IllegalArgumentException("value must be 0 or more");
        int mask = keys.length - 1;
        int i = slot(key, mask);
        while (vals[i] != ABSENT) {
            if (keys[i] == key) {
                vals[i] = value;
                return;
            }
            i = (i + 1) & mask;
        }
        if ((size + 1) * 2 > keys.length) {
            grow();
            put(key, value);
            return;
        }
        keys[i] = key;
        vals[i] = value;
        size++;
    }

    private void grow() {
        long[] ok = keys;
        byte[] ov = vals;
        keys = new long[ok.length * 2];
        vals = new byte[ov.length * 2];
        Arrays.fill(vals, ABSENT);
        size = 0;
        int mask = keys.length - 1;
        for (int j = 0; j < ok.length; j++) {
            if (ov[j] == ABSENT) continue;
            int i = slot(ok[j], mask);
            while (vals[i] != ABSENT) i = (i + 1) & mask;
            keys[i] = ok[j];
            vals[i] = ov[j];
            size++;
        }
    }
}
