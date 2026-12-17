package dev.visudo.army;

import java.util.Locale;

/** Which cells of a box a job works on. */
public enum Shape {
    SOLID("solid"), HOLLOW("hollow"), WALLS("walls"), FLOOR("floor"), ROOF("roof");

    public final String key;

    Shape(String key) {
        this.key = key;
    }

    public static Shape parse(String s) {
        if (s == null) return null;
        String t = s.trim().toLowerCase(Locale.ROOT);
        for (Shape v : values()) if (v.key.equals(t)) return v;
        return null;
    }

    /** True when the cell belongs to this shape of {@code b}. */
    public boolean contains(Box b, int x, int y, int z) {
        return switch (this) {
            case SOLID -> true;
            case HOLLOW -> x == b.x1() || x == b.x2() || y == b.y1() || y == b.y2() || z == b.z1() || z == b.z2();
            case WALLS -> x == b.x1() || x == b.x2() || z == b.z1() || z == b.z2();
            case FLOOR -> y == b.y1();
            case ROOF -> y == b.y2();
        };
    }
}
