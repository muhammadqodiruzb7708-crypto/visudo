package dev.visudo.core.sim;

/**
 * Vanilla yurish/sakrash/tushish fizikasining nusxasi (LivingEntity.aiStep + travelInAir + move).
 *
 * <p>Bir tikning tartibi:
 * <ol>
 *   <li>juda kichik tezliklar nolga tenglanadi;</li>
 *   <li>sakrash: vy = max(vy, jumpPower), sprintda oldinga +0.2;</li>
 *   <li>boshqaruv tezlanishi: yerda speed * 0.216 / slip^3, havoda 0.02 (sprintda 0.026);</li>
 *   <li>to'qnashuv bilan siljish (avval Y, keyin katta gorizontal o'q), kerak bo'lsa zinaga chiqish;</li>
 *   <li>vy = (vy - gravity) * 0.98, vx va vz *= slip * 0.91.</li>
 * </ol>
 */
public final class PhysicsTwin {
    /** Bitta tik natijasi. */
    public enum Outcome { MOVED, LANDED, UNSUPPORTED }

    private static final double EPS = 1e-7;
    private final BoxBuffer boxes = new BoxBuffer();
    private final double[] moved = new double[3];
    private final double[] stepped = new double[3];
    private int lastDamage;
    private double lastImpactFall;

    /** Oxirgi qo'nishdagi zarar (yarim yurak birligida). */
    public int lastDamage() {
        return lastDamage;
    }

    /** Oxirgi qo'nishdagi yiqilish balandligi (blok). */
    public double lastImpactFall() {
        return lastImpactFall;
    }

    /** O'yindagi formula: floor((balandlik + 1e-6 - xavfsiz) * ko'paytuvchi), manfiy bo'lmaydi. */
    public static int fallDamage(double fall, double safeFall, double multiplier) {
        return Math.max(0, (int) Math.floor((fall + 1e-6 - safeFall) * multiplier));
    }

    public Outcome tick(Body b, MoveInput in, SimWorld world) {
        if (b.jumpDelay > 0) b.jumpDelay--;
        if (b.vx * b.vx + b.vz * b.vz < 9e-6) {
            b.vx = 0;
            b.vz = 0;
        }
        if (Math.abs(b.vy) < 0.003) b.vy = 0;
        if (world.unsupported(floor(b.x), floor(b.y + 0.001), floor(b.z))
            || world.unsupported(floor(b.x), floor(b.y - 0.2), floor(b.z))) return Outcome.UNSUPPORTED;

        double yaw = Math.toRadians(in.yaw());
        double sin = Math.sin(yaw), cos = Math.cos(yaw);
        if (in.jump()) {
            if (b.onGround && b.jumpDelay == 0) {
                double power = b.jumpPower * world.jumpFactor(floor(b.x), floor(b.y - 0.500001), floor(b.z));
                b.vy = Math.max(power, b.vy);
                if (in.sprint()) {
                    b.vx += -sin * 0.2;
                    b.vz += cos * 0.2;
                }
                b.jumpDelay = 10;
            }
        } else {
            b.jumpDelay = 0;
        }

        boolean wasOnGround = b.onGround;
        double slip = wasOnGround ? world.slipperiness(floor(b.x), floor(b.y - 0.500001), floor(b.z)) : 1.0;
        double friction = slip * 0.91;
        double accel = wasOnGround ? b.speed * (0.21600002 / (slip * slip * slip)) : in.sprint() ? 0.025999999 : 0.02;
        double side = in.sideways(), fwd = in.forward();
        double len2 = side * side + fwd * fwd;
        if (len2 > 1e-7) {
            double scale = len2 > 1 ? accel / Math.sqrt(len2) : accel;
            side *= scale;
            fwd *= scale;
            b.vx += side * cos - fwd * sin;
            b.vz += fwd * cos + side * sin;
        }

        collide(b, world, b.vx, b.vy, b.vz, moved);
        boolean hitX = Math.abs(moved[0] - b.vx) > EPS, hitY = Math.abs(moved[1] - b.vy) > EPS, hitZ = Math.abs(moved[2] - b.vz) > EPS;
        boolean landing = hitY && b.vy < 0;
        if ((hitX || hitZ) && b.stepHeight > 0 && (wasOnGround || landing)) stepUp(b, world, landing);
        b.x += moved[0];
        b.y += moved[1];
        b.z += moved[2];
        if (hitX) b.vx = Math.abs(moved[0] - b.vx) > EPS ? 0 : b.vx;
        if (hitZ) b.vz = Math.abs(moved[2] - b.vz) > EPS ? 0 : b.vz;
        b.onGround = landing;
        if (hitY) b.vy = 0;

        if (moved[1] < 0) b.fallDistance -= moved[1];
        Outcome result = Outcome.MOVED;
        if (b.onGround) {
            if (!wasOnGround) {
                lastImpactFall = b.fallDistance;
                lastDamage = fallDamage(b.fallDistance, b.safeFall, b.fallMultiplier);
                result = Outcome.LANDED;
            }
            b.fallDistance = 0;
        }

        double factor = world.speedFactor(floor(b.x), floor(b.y - 0.500001), floor(b.z));
        b.vx *= factor;
        b.vz *= factor;
        double gravity = b.slowFalling && b.vy <= 0 ? Math.min(b.gravity, 0.01) : b.gravity;
        if (b.slowFalling) b.fallDistance = 0;
        b.vy = (b.vy - gravity) * 0.98;
        b.vx *= friction;
        b.vz *= friction;
        return result;
    }

    /** To'siqqa urilganda stepHeight gacha ko'tarilib yurib ko'radi; uzoqroq borsa shu natija olinadi. */
    private void stepUp(Body b, SimWorld world, boolean landing) {
        double baseY = landing ? moved[1] : 0;
        double ox = b.x, oy = b.y, oz = b.z;
        b.y += baseY;
        collide(b, world, 0, b.stepHeight, 0, stepped);
        double up = stepped[1];
        b.y += up;
        collide(b, world, b.vx, 0, b.vz, stepped);
        double dx = stepped[0], dz = stepped[2];
        b.x += dx;
        b.z += dz;
        collide(b, world, 0, -up, 0, stepped);
        double down = stepped[1];
        b.x = ox;
        b.y = oy;
        b.z = oz;
        if (dx * dx + dz * dz > moved[0] * moved[0] + moved[2] * moved[2] + EPS) {
            moved[0] = dx;
            moved[1] = baseY + up + down;
            moved[2] = dz;
        }
    }

    /** Tanani (dx, dy, dz) ga siljitishda qutilar ruxsat bergan haqiqiy siljishni {@code out} ga yozadi. */
    private void collide(Body b, SimWorld world, double dx, double dy, double dz, double[] out) {
        double h = b.width / 2;
        double minX = b.x - h, minY = b.y, minZ = b.z - h, maxX = b.x + h, maxY = b.y + b.height, maxZ = b.z + h;
        boxes.clear();
        world.collisions(minX + Math.min(0, dx) - EPS, minY + Math.min(0, dy) - EPS, minZ + Math.min(0, dz) - EPS,
            maxX + Math.max(0, dx) + EPS, maxY + Math.max(0, dy) + EPS, maxZ + Math.max(0, dz) + EPS, boxes);
        double[] d = boxes.data;
        int n = boxes.size;

        for (int i = 0; i < n && dy != 0; i++) {
            int o = i * BoxBuffer.STRIDE;
            if (maxX > d[o] + EPS && minX < d[o + 3] - EPS && maxZ > d[o + 2] + EPS && minZ < d[o + 5] - EPS) {
                if (dy > 0 && maxY <= d[o + 1] + EPS) dy = Math.min(dy, d[o + 1] - maxY);
                else if (dy < 0 && minY >= d[o + 4] - EPS) dy = Math.max(dy, d[o + 4] - minY);
            }
        }
        minY += dy;
        maxY += dy;

        boolean zFirst = Math.abs(dx) < Math.abs(dz);
        for (int pass = 0; pass < 2; pass++) {
            boolean alongZ = (pass == 0) == zFirst;
            double move = alongZ ? dz : dx;
            for (int i = 0; i < n && move != 0; i++) {
                int o = i * BoxBuffer.STRIDE;
                if (maxY <= d[o + 1] + EPS || minY >= d[o + 4] - EPS) continue;
                if (alongZ) {
                    if (maxX <= d[o] + EPS || minX >= d[o + 3] - EPS) continue;
                    if (move > 0 && maxZ <= d[o + 2] + EPS) move = Math.min(move, d[o + 2] - maxZ);
                    else if (move < 0 && minZ >= d[o + 5] - EPS) move = Math.max(move, d[o + 5] - minZ);
                } else {
                    if (maxZ <= d[o + 2] + EPS || minZ >= d[o + 5] - EPS) continue;
                    if (move > 0 && maxX <= d[o] + EPS) move = Math.min(move, d[o] - maxX);
                    else if (move < 0 && minX >= d[o + 3] - EPS) move = Math.max(move, d[o + 3] - minX);
                }
            }
            if (alongZ) {
                dz = move;
                minZ += dz;
                maxZ += dz;
            } else {
                dx = move;
                minX += dx;
                maxX += dx;
            }
        }
        out[0] = dx;
        out[1] = dy;
        out[2] = dz;
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }
}
