package dev.visudo.core;

/**
 * Named colours for the frames and lines drawn on the screen. A name picks one fixed colour, or a colour that moves:
 * "Kamalak" cycles through the hues over time, "Jon" goes from green to red as health drops. Contains no game classes.
 */
public final class Palette {
    public static final String DEFAULT = "Standart", RAINBOW = "Kamalak", HEALTH = "Jon";
    public static final String[] NAMES = {DEFAULT, "Qizil", "To'q sariq", "Sariq", "Yashil", "Havorang", "Ko'k", "Binafsha", "Pushti", "Oq", RAINBOW, HEALTH};

    private static final int[] FIXED = {0, 0xFF4D4D, 0xFF9A3D, 0xFFE03D, 0x4DE070, 0x42E6F0, 0x4D7DFF, 0xA765FF, 0xFF6DC8, 0xFFFFFF};

    private Palette() {
    }

    /**
     * The colour (0xRRGGBB) for a name.
     *
     * @param base    what "Standart" means (the kind's own colour)
     * @param seconds time, for the moving colours
     * @param phase   0..1 offset so that things next to each other do not share a hue
     * @param health  0..1, for "Jon"
     */
    public static int rgb(String name, int base, double seconds, double phase, double health) {
        if (RAINBOW.equals(name)) return hsv(((seconds * 0.25 + phase) % 1.0 + 1.0) % 1.0, 0.75, 1.0);
        if (HEALTH.equals(name)) {
            double h = Math.max(0, Math.min(1, health));
            return hsv(h * 0.33, 0.85, 1.0);
        }
        for (int i = 0; i < NAMES.length && i < FIXED.length; i++) {
            if (NAMES[i].equals(name)) return i == 0 ? base & 0xFFFFFF : FIXED[i];
        }
        return base & 0xFFFFFF;
    }

    /** Menyudagi doiracha ranglari: "Standart" - {@code base}, harakatlanuvchi ranglar - gradient. */
    public static int[] stops(String name, int base) {
        if (RAINBOW.equals(name)) return new int[] {0xFFFF5C5C, 0xFFFFE03D, 0xFF4DE070, 0xFF42B6F0, 0xFFC765FF};
        if (HEALTH.equals(name)) return new int[] {0xFF4DE070, 0xFFFFE03D, 0xFFFF4D4D};
        int c = 0xFF000000 | rgb(name, base, 0, 0, 1);
        return new int[] {c, c};
    }

    /** Hue 0..1, saturation 0..1, value 0..1 to 0xRRGGBB. */
    public static int hsv(double h, double s, double v) {
        double hh = (h - Math.floor(h)) * 6.0;
        int i = (int) Math.floor(hh);
        double f = hh - i, p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f));
        double r, g, b;
        switch (i % 6) {
            case 0 -> { r = v; g = t; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = t; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = t; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return (to255(r) << 16) | (to255(g) << 8) | to255(b);
    }

    private static int to255(double c) {
        return Math.max(0, Math.min(255, (int) Math.round(c * 255)));
    }

    /** Puts an alpha (0..1) in front of an 0xRRGGBB colour. */
    public static int argb(int rgb, double alpha) {
        int a = Math.max(0, Math.min(255, (int) Math.round(alpha * 255)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }
}
