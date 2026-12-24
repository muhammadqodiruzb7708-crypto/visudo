package dev.visudo.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TickRateTest {
    private static long feed(TickRate r, long from, int packets, double tps, long[] nanos) {
        long ticks = from;
        for (int i = 0; i < packets; i++) {
            ticks += 20;
            nanos[0] += (long) (20 / tps * 1e9);
            r.sample(ticks, nanos[0]);
        }
        return ticks;
    }

    @Test
    void followsTheServerAndScalesTimers() {
        TickRate r = new TickRate();
        long[] nanos = {0};
        long t = feed(r, 0, 10, 20, nanos);
        assertEquals(20, r.tps(), 0.01);
        assertEquals(10, r.scale(10)); // kompensatsiya o'chiq
        r.compensate(true);
        assertEquals(10, r.scale(10));
        feed(r, t, 10, 10, nanos);
        assertEquals(10, r.tps(), 0.01);
        assertEquals(20, r.scale(10));
    }

    @Test
    void jitterIsSmoothedAndTimeJumpsAreIgnored() {
        TickRate r = new TickRate();
        long ticks = 0, nanos = 0;
        for (int i = 0; i < 100; i++) {
            ticks += 20;
            nanos += i % 2 == 0 ? 900_000_000L : 1_100_000_000L;
            r.sample(ticks, nanos);
        }
        assertEquals(19, r.tps(), 1.2);
        int before = r.samples();
        r.sample(ticks + 100_000, nanos + 1_000_000_000L); // /time kabi sakrash
        assertEquals(before, r.samples());
    }
}
