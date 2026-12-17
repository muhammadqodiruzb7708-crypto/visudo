package dev.visudo.army;

import java.util.ArrayList;
import java.util.List;

/** A block-aligned box, both corners included. The constructor puts the corners in order. */
public record Box(int x1, int y1, int z1, int x2, int y2, int z2) {
    public Box {
        if (x1 > x2) {
            int t = x1;
            x1 = x2;
            x2 = t;
        }
        if (y1 > y2) {
            int t = y1;
            y1 = y2;
            y2 = t;
        }
        if (z1 > z2) {
            int t = z1;
            z1 = z2;
            z2 = t;
        }
    }

    public int sizeX() {
        return x2 - x1 + 1;
    }

    public int sizeY() {
        return y2 - y1 + 1;
    }

    public int sizeZ() {
        return z2 - z1 + 1;
    }

    public long volume() {
        return (long) sizeX() * sizeY() * sizeZ();
    }

    public boolean contains(int x, int y, int z) {
        return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
    }

    public double centerX() {
        return (x1 + x2 + 1) / 2.0;
    }

    public double centerY() {
        return (y1 + y2 + 1) / 2.0;
    }

    public double centerZ() {
        return (z1 + z2 + 1) / 2.0;
    }

    /** Cuts the box into at most {@code parts} slabs across its longer horizontal side. Slabs never overlap. */
    public List<Box> split(int parts) {
        List<Box> out = new ArrayList<>();
        boolean alongX = sizeX() >= sizeZ();
        int len = alongX ? sizeX() : sizeZ();
        int n = Math.max(1, Math.min(parts, len));
        int base = len / n, extra = len % n, at = alongX ? x1 : z1;
        for (int i = 0; i < n; i++) {
            int w = base + (i < extra ? 1 : 0);
            out.add(alongX ? new Box(at, y1, z1, at + w - 1, y2, z2) : new Box(x1, y1, at, x2, y2, at + w - 1));
            at += w;
        }
        return out;
    }
}
