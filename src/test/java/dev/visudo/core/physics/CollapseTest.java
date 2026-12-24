package dev.visudo.core.physics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CollapseTest {
    private static Collapse floor() {
        Collapse c = new Collapse(21, 8, 5);
        for (int x = 0; x < 21; x++) for (int z = 0; z < 5; z++) c.set(x, 0, z, Collapse.SOLID);
        return c;
    }

    @Test
    void sandColumnFallsWhenItsSupportGoes() {
        Collapse c = floor();
        c.set(5, 1, 2, Collapse.SOLID);
        for (int y = 2; y < 6; y++) c.set(5, y, 2, Collapse.GRAVITY);
        assertEquals(4, c.falls(5, 1, 2));
        assertEquals(3, c.falls(5, 2, 2));
        assertEquals(0, c.falls(5, 5, 2));
    }

    @Test
    void scaffoldBridgeFallsPastSixBlocks() {
        Collapse c = floor();
        for (int y = 1; y <= 3; y++) c.set(2, y, 2, Collapse.SCAFFOLD);
        for (int x = 3; x <= 8; x++) c.set(x, 3, 2, Collapse.SCAFFOLD); // masofa 1..6
        assertEquals(0, c.falls(8, 3, 2));
        assertEquals(8, c.falls(2, 1, 2)); // ustun va butun ko'prik
    }

    @Test
    void secondSupportKeepsItUp() {
        Collapse c = floor();
        for (int y = 1; y <= 3; y++) {
            c.set(2, y, 2, Collapse.SCAFFOLD);
            c.set(8, y, 2, Collapse.SCAFFOLD);
        }
        for (int x = 3; x <= 7; x++) c.set(x, 3, 2, Collapse.SCAFFOLD);
        assertEquals(1, c.falls(2, 1, 2)); // faqat o'rtadagi blok: eng tepasi ikkinchi ustundan 6-masofada turadi
    }
}
