package dev.visudo.core;

/**
 * O'yinchi harakatining oddiy vanilla modeli: yurish, yugurish, sakrash va yiqilish.
 * Faqat to'liq kub bloklar hisobga olinadi (yarim blok, zina, suv, narvon, effektlar yo'q).
 *
 * <p>Har tikda: 1) tezlikka boshqaruv qo'shiladi; 2) to'qnashuv bilan siljiladi;
 * 3) vy = (vy - 0.08) * 0.98, gorizontal tezlik ishqalanishga ko'paytiriladi.
 */
public final class PlayerPhysics {
    public static final double GRAVITY = 0.08, DRAG = 0.98, JUMP = 0.42;
    private static final double HALF = 0.3, HEIGHT = 1.8, EPS = 1.0E-7;

    /** (x, y, z) katagida to'liq blok bormi. */
    public interface Blocks {
        boolean solid(int x, int y, int z);
    }

    /** O'zgaruvchan holat: har tikda yangi obyekt yaratilmaydi. (x, y, z) - oyoq ostining markazi. */
    public static final class State {
        public double x, y, z, vx, vy, vz, fall;
        public boolean onGround;
    }

    private PlayerPhysics() {
    }

    /**
     * Bir tik. {@code forward} va {@code left} -1..1; {@code yaw} gradusda (0 = +Z).
     * {@code slip} - ostidagi blok sirpanchiqligi (oddiy 0.6, muz 0.98).
     */
    public static void tick(State s, Blocks world, double forward, double left, double yaw, boolean sprint, boolean jump, double slip) {
        if (jump && s.onGround) {
            s.vy = JUMP;
            if (sprint && forward > 0) {
                double r = Math.toRadians(yaw);
                s.vx -= Math.sin(r) * 0.2;
                s.vz += Math.cos(r) * 0.2;
            }
        }
        double friction = s.onGround ? slip * 0.91 : 0.91;
        double accel = s.onGround ? (sprint ? 0.13 : 0.1) * 0.216 / (slip * slip * slip) : (sprint ? 0.026 : 0.02);
        double f = forward * 0.98, l = left * 0.98;
        double len = Math.sqrt(f * f + l * l);
        if (len > 1) {
            f /= len;
            l /= len;
        }
        double r = Math.toRadians(yaw), sin = Math.sin(r), cos = Math.cos(r);
        s.vx += (l * cos - f * sin) * accel;
        s.vz += (f * cos + l * sin) * accel;
        move(s, world);
        s.vy = (s.vy - GRAVITY) * DRAG;
        s.vx *= friction;
        s.vz *= friction;
    }

    /** Vanilla tartibi: avval Y, keyin gorizontal o'qlardan kattasi. */
    private static void move(State s, Blocks world) {
        double dy = sweep(s, world, 1, s.vy);
        s.y += dy;
        s.onGround = s.vy < 0 && dy != s.vy;
        if (s.onGround) s.fall = 0;
        else if (dy < 0) s.fall -= dy;
        if (dy != s.vy) s.vy = 0;
        if (Math.abs(s.vx) >= Math.abs(s.vz)) {
            moveX(s, world);
            moveZ(s, world);
        } else {
            moveZ(s, world);
            moveX(s, world);
        }
    }

    private static void moveX(State s, Blocks world) {
        double d = sweep(s, world, 0, s.vx);
        s.x += d;
        if (d != s.vx) s.vx = 0;
    }

    private static void moveZ(State s, Blocks world) {
        double d = sweep(s, world, 2, s.vz);
        s.z += d;
        if (d != s.vz) s.vz = 0;
    }

    /** Bitta o'q (0 = X, 1 = Y, 2 = Z) bo'ylab to'qnashuvsiz eng katta siljish. */
    private static double sweep(State s, Blocks world, int axis, double d) {
        if (d == 0) return 0;
        double minX = s.x - HALF, maxX = s.x + HALF, minY = s.y, maxY = s.y + HEIGHT, minZ = s.z - HALF, maxZ = s.z + HALF;
        int x0 = floor(minX + (axis == 0 ? Math.min(d, 0) : EPS)), x1 = floor(maxX + (axis == 0 ? Math.max(d, 0) : -EPS));
        int y0 = floor(minY + (axis == 1 ? Math.min(d, 0) : EPS)), y1 = floor(maxY + (axis == 1 ? Math.max(d, 0) : -EPS));
        int z0 = floor(minZ + (axis == 2 ? Math.min(d, 0) : EPS)), z1 = floor(maxZ + (axis == 2 ? Math.max(d, 0) : -EPS));
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    if (!world.solid(x, y, z)) continue;
                    int cell = axis == 0 ? x : axis == 1 ? y : z;
                    double lo = axis == 0 ? minX : axis == 1 ? minY : minZ;
                    double hi = axis == 0 ? maxX : axis == 1 ? maxY : maxZ;
                    if (d > 0 && cell >= hi - EPS) d = Math.min(d, cell - hi);
                    else if (d < 0 && cell + 1 <= lo + EPS) d = Math.max(d, cell + 1 - lo);
                }
            }
        }
        return d;
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }
}
