package dev.visudo.army;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.Random;
import org.junit.Test;

public class ColumnCodecTest {
    @Test
    public void roundTripKeepsEveryBlock() throws Exception {
        Random r = new Random(7);
        ColumnCodec.Encoder e = new ColumnCodec.Encoder();
        int[] tops = new int[256];
        int[][] want = new int[256][];
        for (int c = 0; c < 256; c++) {
            tops[c] = 60 + r.nextInt(40);
            int n = r.nextInt(8);
            int[] ys = new int[n], st = new int[n];
            int y = tops[c] - r.nextInt(2);
            for (int i = 0; i < n; i++) {
                ys[i] = y;
                st[i] = r.nextInt(900);
                y -= 1 + r.nextInt(4);
            }
            e.column(tops[c], ys, st, n);
            want[c] = new int[n * 2];
            for (int i = 0; i < n; i++) {
                want[c][i * 2] = ys[i];
                want[c][i * 2 + 1] = st[i];
            }
        }
        byte[] packed = e.finish();
        int[][] got = ColumnCodec.decode(ColumnCodec.inflate(packed), tops);
        for (int c = 0; c < 256; c++) assertArrayEquals("column " + c, want[c], got[c]);
    }

    @Test
    public void emptyChunkIsTiny() {
        ColumnCodec.Encoder e = new ColumnCodec.Encoder();
        for (int c = 0; c < 256; c++) e.column(0, new int[0], new int[0], 0);
        assertEquals(256, e.raw().length);
        assertEquals(true, e.finish().length < 40);
    }

    @Test(expected = IllegalArgumentException.class)
    public void blocksMustGoDown() {
        new ColumnCodec.Encoder().column(10, new int[] {5, 7}, new int[] {1, 2}, 2);
    }

    @Test(expected = IllegalStateException.class)
    public void needsAllColumns() {
        new ColumnCodec.Encoder().raw();
    }
}
