package dev.visudo.core.net;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JitterTest {
    @Test
    void steadyPingHasNoJitter() {
        Jitter j = new Jitter();
        for (int i = 0; i < 50; i++) j.add(80);
        assertEquals(80, j.mean(), 1e-6);
        assertEquals(0, j.jitter(), 1e-6);
        assertEquals(80, j.bufferMillis(), 1e-6);
    }

    @Test
    void zigzagPingRaisesJitter() {
        Jitter j = new Jitter();
        for (int i = 0; i < 200; i++) j.add(i % 2 == 0 ? 60 : 100);
        assertTrue(j.jitter() > 30 && j.jitter() < 41, "" + j.jitter());
        assertTrue(j.bufferMillis() > j.mean());
    }

    @Test
    void badSamplesAreIgnored() {
        Jitter j = new Jitter();
        j.add(-5);
        j.add(1e9);
        assertEquals(0, j.samples());
    }

    @Test
    void bufferIsCapped() {
        Jitter j = new Jitter();
        j.add(900);
        assertEquals(250, j.bufferMillis(), 1e-9);
        assertTrue(j.slow());
    }

    @Test
    void resetStartsOver() {
        Jitter j = new Jitter();
        j.add(50);
        j.reset();
        assertFalse(j.slow());
        assertEquals(0, j.samples());
    }
}
