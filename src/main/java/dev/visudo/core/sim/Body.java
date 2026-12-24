package dev.visudo.core.sim;

/**
 * O'yinchining fizik holati. O'zgaruvchan obyekt: simulyatsiya uni joyida yangilaydi.
 * Standart qiymatlar vanilla o'yinchisiniki.
 */
public final class Body {
    public double x, y, z;
    public double vx, vy, vz;
    public boolean onGround;
    public double fallDistance;
    /** Sakrashlar orasidagi majburiy tanaffus (tik). */
    public int jumpDelay;

    public double width = 0.6, height = 1.8;
    /** MOVEMENT_SPEED atributi: yurishda 0.1, sprintda 0.13. */
    public double speed = 0.1;
    public double jumpPower = 0.42;
    public double gravity = 0.08;
    public double stepHeight = 0.6;
    public double safeFall = 3.0;
    public double fallMultiplier = 1.0;
    public boolean slowFalling;

    public Body at(double px, double py, double pz) {
        x = px;
        y = py;
        z = pz;
        return this;
    }

    public void copyFrom(Body b) {
        x = b.x;
        y = b.y;
        z = b.z;
        vx = b.vx;
        vy = b.vy;
        vz = b.vz;
        onGround = b.onGround;
        fallDistance = b.fallDistance;
        jumpDelay = b.jumpDelay;
        width = b.width;
        height = b.height;
        speed = b.speed;
        jumpPower = b.jumpPower;
        gravity = b.gravity;
        stepHeight = b.stepHeight;
        safeFall = b.safeFall;
        fallMultiplier = b.fallMultiplier;
        slowFalling = b.slowFalling;
    }
}
