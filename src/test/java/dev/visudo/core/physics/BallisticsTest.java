package dev.visudo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.visudo.core.sim.BoxBuffer;
import dev.visudo.core.sim.SimWorld;
import org.junit.jupiter.api.Test;

class BallisticsTest {
    private static SimWorld world(double wallZ) {
        return new SimWorld() {
            public void collisions(double ax, double ay, double az, double bx, double by, double bz, BoxBuffer out) {
                if (ay < 0) out.add(-1000, -1, -1000, 1000, 0, 1000);
                if (bz > wallZ && az < wallZ + 1) out.add(-1000, 0, wallZ, 1000, 100, wallZ + 1);
            }

            public double slipperiness(int x, int y, int z) { return 0.6; }
            public double speedFactor(int x, int y, int z) { return 1; }
            public double jumpFactor(int x, int y, int z) { return 1; }
            public boolean unsupported(int x, int y, int z) { return false; }
        };
    }

    @Test
    void landsOnTheFloorWhereTheRecurrenceSays() {
        double[] v = Ballistics.launch(0, -20);
        var hit = new Ballistics().fly(0, 1.52, 0, v[0], v[1], v[2], world(10_000));
        double y = 1.52, z = 0, vy = v[1], vz = v[2];
        while (true) {
            vy = (vy - 0.03) * 0.99;
            vz *= 0.99;
            if (y + vy <= 0) break;
            y += vy;
            z += vz;
        }
        assertTrue(hit.top());
        assertEquals(0, hit.y(), 1e-9);
        assertEquals(z + vz * (y / -vy), hit.z(), 1e-9);
    }

    @Test
    void wallStopsItAndSideHitIsNotALandingSpot() {
        double[] v = Ballistics.launch(0, 0);
        var hit = new Ballistics().fly(0, 50, 0, v[0], v[1], v[2], world(5));
        assertEquals(5, hit.z(), 1e-9);
        assertTrue(!hit.top());
    }

    @Test
    void neverHittingAnythingGivesNull() {
        assertNull(new Ballistics().fly(0, 1e6, 0, 0.1, 0, 0, world(10_000)));
    }
}
