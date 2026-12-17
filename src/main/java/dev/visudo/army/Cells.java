package dev.visudo.army;

/** The block cells of a job, as flat x,y,z triples in the order a worker visits them. */
public final class Cells {
    private Cells() {
    }

    /**
     * Cells of {@code part} that belong to {@code shape} of the whole box {@code full}. Rows go bottom-up or top-down
     * (miners start at the top so they never stand in a hole they dug), then along x, then along z.
     */
    public static int[] list(Box full, Box part, Shape shape, boolean topDown) {
        long cap = part.volume();
        if (cap > 2_000_000L) throw new IllegalArgumentException("box too big");
        int[] buf = new int[(int) cap * 3];
        int n = 0;
        int y0 = topDown ? part.y2() : part.y1(), y1 = topDown ? part.y1() : part.y2(), dy = topDown ? -1 : 1;
        for (int y = y0; topDown ? y >= y1 : y <= y1; y += dy) {
            for (int x = part.x1(); x <= part.x2(); x++) {
                for (int z = part.z1(); z <= part.z2(); z++) {
                    if (!shape.contains(full, x, y, z)) continue;
                    buf[n++] = x;
                    buf[n++] = y;
                    buf[n++] = z;
                }
            }
        }
        return java.util.Arrays.copyOf(buf, n);
    }
}
