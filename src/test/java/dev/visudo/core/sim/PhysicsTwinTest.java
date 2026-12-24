package dev.visudo.core.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Kutilgan sonlar o'yinning ma'lum ko'rsatkichlari: yurish 4.317, sprint 5.612 blok/s, sakrash 1.2522 blok. */
class PhysicsTwinTest {
    /** Cheksiz tekis pol (y = 0) va ixtiyoriy qo'shimcha qutilar. */
    static final class Flat implements SimWorld {
        final List<double[]> extra = new ArrayList<>();
        double slip = 0.6;
        boolean floor = true, water = false;

        @Override
        public void collisions(double ax, double ay, double az, double bx, double by, double bz, BoxBuffer out) {
            if (floor && ay < 0) out.add(-1000, -1, -1000, 1000, 0, 1000);
            for (double[] b : extra) {
                if (bx > b[0] && ax < b[3] && by > b[1] && ay < b[4] && bz > b[2] && az < b[5]) out.add(b[0], b[1], b[2], b[3], b[4], b[5]);
            }
        }

        public double slipperiness(int x, int y, int z) { return slip; }
        public double speedFactor(int x, int y, int z) { return 1; }
        public double jumpFactor(int x, int y, int z) { return 1; }
        public boolean unsupported(int x, int y, int z) { return water; }
    }

    private static Body standing() {
        Body b = new Body().at(0, 0, 0);
        b.onGround = true;
        return b;
    }

    private static double steadySpeed(boolean sprint) {
        PhysicsTwin twin = new PhysicsTwin();
        Flat world = new Flat();
        Body b = standing();
        if (sprint) b.speed = 0.13;
        MoveInput in = new MoveInput(0, 0.98, false, sprint, 0);
        for (int i = 0; i < 100; i++) twin.tick(b, in, world);
        double z = b.z;
        twin.tick(b, in, world);
        return (b.z - z) * 20;
    }

    @Test
    void walkingAndSprintingSpeedsMatchTheGame() {
        assertEquals(4.317, steadySpeed(false), 0.01);
        assertEquals(5.612, steadySpeed(true), 0.01);
    }

    @Test
    void jumpReachesTheVanillaHeight() {
        PhysicsTwin twin = new PhysicsTwin();
        Body b = standing();
        double top = 0;
        boolean landed = false;
        for (int i = 0; i < 20 && !landed; i++) {
            landed = twin.tick(b, new MoveInput(0, 0, i == 0, false, 0), new Flat()) == PhysicsTwin.Outcome.LANDED;
            top = Math.max(top, b.y);
        }
        assertEquals(1.2522, top, 0.0005);
        assertTrue(landed);
        assertEquals(0, twin.lastDamage());
    }

    @Test
    void freeFallFollowsGravityAndDrag() {
        PhysicsTwin twin = new PhysicsTwin();
        Flat world = new Flat();
        world.floor = false;
        Body b = new Body().at(0, 100, 0);
        for (int i = 0; i < 30; i++) twin.tick(b, MoveInput.IDLE, world);
        assertEquals(-3.92 * (1 - Math.pow(0.98, 30)), b.vy, 1e-9);
    }

    @Test
    void longFallHurtsByTheGameFormula() {
        PhysicsTwin twin = new PhysicsTwin();
        Body b = new Body().at(0.5, 10, 0.5);
        PhysicsTwin.Outcome out = PhysicsTwin.Outcome.MOVED;
        for (int i = 0; i < 100 && out != PhysicsTwin.Outcome.LANDED; i++) out = twin.tick(b, MoveInput.IDLE, new Flat());
        assertEquals(PhysicsTwin.Outcome.LANDED, out);
        assertEquals(0, b.y, 1e-9);
        assertEquals(7, twin.lastDamage()); // 10 blok: floor(10 - 3)
        assertEquals(0, PhysicsTwin.fallDamage(3.0, 3.0, 1));
        assertEquals(1, PhysicsTwin.fallDamage(4.0, 3.0, 1));
    }

    @Test
    void slabIsSteppedUpButFullBlockStops() {
        for (double height : new double[] {0.5, 1.0}) {
            PhysicsTwin twin = new PhysicsTwin();
            Flat world = new Flat();
            world.extra.add(new double[] {-5, 0, 2, 5, height, 30});
            Body b = standing();
            for (int i = 0; i < 40; i++) twin.tick(b, new MoveInput(0, 0.98, false, false, 0), world);
            if (height <= 0.6) {
                assertEquals(height, b.y, 1e-6);
                assertTrue(b.z > 3, "z=" + b.z);
            } else {
                assertEquals(0, b.y, 1e-6);
                assertEquals(1.7, b.z, 1e-6);
            }
        }
    }

    @Test
    void iceKeepsSlidingAndWaterStopsThePrediction() {
        PhysicsTwin twin = new PhysicsTwin();
        Flat ice = new Flat();
        ice.slip = 0.98;
        Body b = standing();
        b.vz = 0.2;
        for (int i = 0; i < 10; i++) twin.tick(b, MoveInput.IDLE, ice);
        assertTrue(b.z > 1.2, "z=" + b.z);
        Flat water = new Flat();
        water.water = true;
        assertEquals(PhysicsTwin.Outcome.UNSUPPORTED, twin.tick(b, MoveInput.IDLE, water));
    }
}
