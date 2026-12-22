package dev.visudo.army;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The wire format of the visible blocks of one chunk, for the web map. For each of the 256 columns (x + 16 * z) there is a
 * count, then for every block from the top down the distance to the block above it (the first one counts from the column's
 * top height, which the page knows) and its block-state number. Numbers are varints; the whole thing is raw-deflated.
 * The page reads it with DecompressionStream("deflate-raw").
 */
public final class ColumnCodec {
    private ColumnCodec() {
    }

    /** Collects columns one after another (column 0 first). */
    public static final class Encoder {
        private final ByteArrayOutputStream out = new ByteArrayOutputStream(4096);
        private int columns;
        private int blocks;

        /** {@code ys} must be strictly descending and not above {@code top}; {@code states} are block-state numbers (>= 0). */
        public void column(int top, int[] ys, int[] states, int n) {
            if (columns >= 256) throw new IllegalStateException("more than 256 columns");
            varint(n);
            int prev = top;
            for (int i = 0; i < n; i++) {
                if (ys[i] > prev || (i > 0 && ys[i] >= prev)) throw new IllegalArgumentException("blocks must go downwards");
                varint(prev - ys[i]);
                varint(states[i]);
                prev = ys[i];
            }
            columns++;
            blocks += n;
        }

        public int blocks() {
            return blocks;
        }

        private void varint(int v) {
            while ((v & ~0x7F) != 0) {
                out.write((v & 0x7F) | 0x80);
                v >>>= 7;
            }
            out.write(v);
        }

        /** The raw bytes (before deflating). */
        public byte[] raw() {
            if (columns != 256) throw new IllegalStateException("need 256 columns, have " + columns);
            return out.toByteArray();
        }

        public byte[] finish() {
            return deflate(raw());
        }
    }

    public static byte[] deflate(byte[] raw) {
        Deflater d = new Deflater(Deflater.BEST_SPEED, true);
        try {
            d.setInput(raw);
            d.finish();
            ByteArrayOutputStream o = new ByteArrayOutputStream(raw.length / 2 + 16);
            byte[] buf = new byte[4096];
            while (!d.finished()) {
                int n = d.deflate(buf);
                o.write(buf, 0, n);
            }
            return o.toByteArray();
        } finally {
            d.end();
        }
    }

    public static byte[] inflate(byte[] data) throws DataFormatException {
        Inflater inf = new Inflater(true);
        try {
            inf.setInput(data);
            ByteArrayOutputStream o = new ByteArrayOutputStream(data.length * 3);
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break;
                o.write(buf, 0, n);
            }
            return o.toByteArray();
        } finally {
            inf.end();
        }
    }

    /** Reads raw (inflated) bytes back: result[c] = {y0, s0, y1, s1, ...} for column c. {@code tops} are the column tops. */
    public static int[][] decode(byte[] raw, int[] tops) {
        int[][] cols = new int[256][];
        int[] p = {0};
        for (int c = 0; c < 256; c++) {
            int n = varint(raw, p);
            int[] a = new int[n * 2];
            int y = tops[c];
            for (int i = 0; i < n; i++) {
                y -= varint(raw, p);
                a[i * 2] = y;
                a[i * 2 + 1] = varint(raw, p);
            }
            cols[c] = a;
        }
        return cols;
    }

    private static int varint(byte[] b, int[] p) {
        int v = 0, shift = 0, x;
        do {
            x = b[p[0]++] & 0xFF;
            v |= (x & 0x7F) << shift;
            shift += 7;
        } while ((x & 0x80) != 0);
        return v;
    }
}
