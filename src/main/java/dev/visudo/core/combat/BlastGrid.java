package dev.visudo.core.combat;

/**
 * Portlash uchun bloklar to'ri (Minecraft'siz). Ikki narsani o'yin kabi hisoblaydi:
 * <ul>
 * <li>qaysi bloklar buziladi (ServerExplosion): kub sirtiga 1352 nur, har biri {@code kuch × koeffitsient} bilan
 * boshlanadi; 0.3 blokli har qadamda blok chidamliligi {@code (r + 0.3) × 0.3} va yana 0.225 ayiriladi.
 * O'yinda koeffitsient tasodifiy 0.7..1.3: 0.7 bilan "aniq buziladi", 1.3 bilan "buzilishi mumkin" chiqadi;</li>
 * <li>portlash tananing qancha qismini "ko'radi": tana bo'ylab nuqtalardan markazgacha nur.</li>
 * </ul>
 * Faqat to'liq kub bloklar nurni to'sadi. Zina yoki plita to'smaydi deb olinadi: zarar kattaroq chiqadi,
 * o'zingiz uchun bu xavfsiz tomon. To'rdan tashqarisi havo.
 */
public final class BlastGrid {
    /** Aniq buziladigan va buzilishi mumkin bo'lgan bloklar uchun nur koeffitsientlari. */
    public static final double SURE = 0.7, POSSIBLE = 1.3;
    private static final float AIR = -1;
    private static final double[] RAYS = rays();

    private final int ox, oy, oz, size;
    private final float[] resistance;
    private final boolean[] full;

    /** {@code size}³ to'r, pastki burchagi (ox, oy, oz). Boshida hammasi havo. */
    public BlastGrid(int ox, int oy, int oz, int size) {
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.size = size;
        resistance = new float[size * size * size];
        full = new boolean[resistance.length];
        java.util.Arrays.fill(resistance, AIR);
    }

    private BlastGrid(BlastGrid g) {
        ox = g.ox;
        oy = g.oy;
        oz = g.oz;
        size = g.size;
        resistance = g.resistance.clone();
        full = g.full.clone();
    }

    public BlastGrid copy() {
        return new BlastGrid(this);
    }

    private int index(int x, int y, int z) {
        int i = x - ox, j = y - oy, k = z - oz;
        if (i < 0 || j < 0 || k < 0 || i >= size || j >= size || k >= size) return -1;
        return (i * size + j) * size + k;
    }

    /** Blok qo'yadi. {@code blastResistance} manfiy bo'lsa katak havo. */
    public void set(int x, int y, int z, float blastResistance, boolean fullCube) {
        int i = index(x, y, z);
        if (i < 0) return;
        resistance[i] = blastResistance < 0 ? AIR : blastResistance;
        full[i] = blastResistance >= 0 && fullCube;
    }

    public boolean isAir(int x, int y, int z) {
        int i = index(x, y, z);
        return i < 0 || resistance[i] < 0;
    }

    private static double[] rays() {
        double[] out = new double[1352 * 3];
        int n = 0;
        for (int i = 0; i < 16; i++) {
            for (int j = 0; j < 16; j++) {
                for (int k = 0; k < 16; k++) {
                    if (i != 0 && i != 15 && j != 0 && j != 15 && k != 0 && k != 15) continue;
                    double x = i / 15.0 * 2 - 1, y = j / 15.0 * 2 - 1, z = k / 15.0 * 2 - 1;
                    double l = Math.sqrt(x * x + y * y + z * z);
                    out[n++] = x / l;
                    out[n++] = y / l;
                    out[n++] = z / l;
                }
            }
        }
        return out;
    }

    /** (cx, cy, cz) dagi portlash buzadigan bloklarni havoga aylantiradi; nechta blok yo'qolganini qaytaradi. */
    public int explode(double cx, double cy, double cz, double power, double factor) {
        boolean[] broken = new boolean[resistance.length];
        for (int r = 0; r < RAYS.length; r += 3) {
            double x = cx, y = cy, z = cz, strength = power * factor;
            while (strength > 0) {
                int i = index((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
                if (i >= 0 && resistance[i] >= 0) {
                    strength -= (resistance[i] + 0.3) * 0.3;
                    if (strength > 0) broken[i] = true;
                }
                x += RAYS[r] * 0.3;
                y += RAYS[r + 1] * 0.3;
                z += RAYS[r + 2] * 0.3;
                strength -= 0.225;
            }
        }
        int count = 0;
        for (int i = 0; i < broken.length; i++) {
            if (!broken[i]) continue;
            resistance[i] = AIR;
            full[i] = false;
            count++;
        }
        return count;
    }

    /** Kesma to'liq blokka urilmasdan o'tadimi (kataklar bo'ylab DDA). */
    public boolean clear(double x0, double y0, double z0, double x1, double y1, double z1) {
        int x = (int) Math.floor(x0), y = (int) Math.floor(y0), z = (int) Math.floor(z0);
        double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double tx = first(x0, dx), ty = first(y0, dy), tz = first(z0, dz);
        double px = dx == 0 ? Double.MAX_VALUE : Math.abs(1 / dx);
        double py = dy == 0 ? Double.MAX_VALUE : Math.abs(1 / dy);
        double pz = dz == 0 ? Double.MAX_VALUE : Math.abs(1 / dz);
        while (true) {
            int i = index(x, y, z);
            if (i >= 0 && full[i]) return false;
            double t = Math.min(tx, Math.min(ty, tz));
            // Kristal markazi obsidianning ustki yuzasida yotadi: kesma oxiri chegarada bo'lsa, narigi katakka o'tmaydi.
            if (t >= 1 - 1e-9) return true;
            if (tx == t) {
                x += sx;
                tx += px;
            } else if (ty == t) {
                y += sy;
                ty += py;
            } else {
                z += sz;
                tz += pz;
            }
        }
    }

    private static double first(double from, double delta) {
        if (delta == 0) return Double.MAX_VALUE;
        double cell = Math.floor(from);
        return delta > 0 ? (cell + 1 - from) / delta : (from - cell) / -delta;
    }

    /**
     * Portlash (cx, cy, cz) oyog'i (x, y, z) da turgan {@code width × height} tananing qancha qismini ko'radi (0..1).
     * Nuqtalar to'ri o'yinnikiga teng.
     */
    public double exposure(double cx, double cy, double cz, double x, double y, double z, double width, double height) {
        double sx = 1.0 / (width * 2 + 1), sy = 1.0 / (height * 2 + 1);
        double shift = (1.0 - Math.floor(1.0 / sx) * sx) / 2.0;
        int seen = 0, total = 0;
        for (double fx = 0; fx <= 1.0; fx += sx) {
            for (double fy = 0; fy <= 1.0; fy += sy) {
                for (double fz = 0; fz <= 1.0; fz += sx) {
                    double px = x - width / 2 + fx * width + shift, py = y + fy * height, pz = z - width / 2 + fz * width + shift;
                    if (clear(px, py, pz, cx, cy, cz)) seen++;
                    total++;
                }
            }
        }
        return total == 0 ? 0 : (double) seen / total;
    }
}
