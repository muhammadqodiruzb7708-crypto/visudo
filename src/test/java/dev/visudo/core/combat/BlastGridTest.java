package dev.visudo.core.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BlastGridTest {
    private static BlastGrid grid() {
        return new BlastGrid(-8, -8, -8, 17);
    }

    @Test
    void wallHidesTheBodyUntilItIsBlownUp() {
        BlastGrid g = grid();
        for (int y = 0; y < 4; y++) {
            for (int z = -3; z <= 3; z++) g.set(2, y, z, 0.5f, true); // dirt
        }
        assertEquals(0, g.exposure(0.5, 1, 0.5, 4.5, 0, 0.5, 0.6, 1.8), 1e-9);
        assertTrue(g.explode(0.5, 1, 0.5, 6, BlastGrid.SURE) > 0);
        assertEquals(1, g.exposure(0.5, 1, 0.5, 4.5, 0, 0.5, 0.6, 1.8), 1e-9);
    }

    @Test
    void crystalRestingOnItsBaseSeesTheWholeBody() {
        BlastGrid g = grid();
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) g.set(x, -1, z, 1200, true);
        }
        // the centre of a crystal lies exactly on the top face of the floor
        assertEquals(1, g.exposure(0.5, 0, 0.5, 3.5, 0, 0.5, 0.6, 1.8), 1e-9);
        assertEquals(1, g.exposure(0.5, 0, 0.5, -2.5, 0, -2.5, 0.6, 1.8), 1e-9);
    }

    @Test
    void obsidianSurvives() {
        BlastGrid g = grid();
        g.set(1, 0, 0, 1200, true);
        assertEquals(0, g.explode(0.5, 1, 0.5, 6, BlastGrid.POSSIBLE));
        assertFalse(g.isAir(1, 0, 0));
    }

    @Test
    void strongerRaysBreakAtLeastAsMuch() {
        BlastGrid g = grid();
        for (int x = -6; x <= 6; x++) {
            for (int z = -6; z <= 6; z++) {
                for (int y = -6; y < 0; y++) g.set(x, y, z, 6, true); // stone
            }
        }
        int sure = g.copy().explode(0.5, 0, 0.5, 6, BlastGrid.SURE);
        int possible = g.copy().explode(0.5, 0, 0.5, 6, BlastGrid.POSSIBLE);
        assertTrue(sure > 0 && possible >= sure, sure + " " + possible);
    }

    @Test
    void partialBlocksDoNotShield() {
        BlastGrid g = grid();
        for (int y = 0; y < 3; y++) g.set(2, y, 0, 6, false);
        assertEquals(1, g.exposure(0.5, 1, 0.5, 4.5, 0, 0.5, 0.6, 1.8), 1e-9);
    }
}
