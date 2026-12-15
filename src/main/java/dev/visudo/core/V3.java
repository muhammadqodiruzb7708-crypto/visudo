package dev.visudo.core;

/** A plain 3D vector (no Minecraft types) used by the flight maths so it can be unit tested. */
public record V3(double x, double y, double z) {
    public static final V3 ZERO = new V3(0, 0, 0);

    public V3 plus(V3 o) {
        return new V3(x + o.x, y + o.y, z + o.z);
    }

    public V3 minus(V3 o) {
        return new V3(x - o.x, y - o.y, z - o.z);
    }

    public V3 times(double k) {
        return new V3(x * k, y * k, z * k);
    }

    public double length() {
        return Math.sqrt(x * x + y * y + z * z);
    }

    public double horizontal() {
        return Math.sqrt(x * x + z * z);
    }

    /** Same direction, length 1 (the zero vector stays zero). */
    public V3 unit() {
        double l = length();
        return l < 1e-12 ? ZERO : times(1 / l);
    }
}
