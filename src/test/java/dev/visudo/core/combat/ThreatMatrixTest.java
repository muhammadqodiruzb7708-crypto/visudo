package dev.visudo.core.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ThreatMatrixTest {
    private static ThreatMatrix.Foe foe(int id, double x, double z, double attack) {
        return new ThreatMatrix.Foe(id, x, z, 0, 0, 20, 0, attack);
    }

    @Test
    void weaponDistanceAndApproachRaiseTheScore() {
        assertTrue(ThreatMatrix.score(foe(1, 3, 0, 8), 0, 0) > ThreatMatrix.score(foe(2, 3, 0, 3), 0, 0));
        assertTrue(ThreatMatrix.score(foe(1, 3, 0, 5), 0, 0) > ThreatMatrix.score(foe(2, 9, 0, 5), 0, 0));
        ThreatMatrix.Foe coming = new ThreatMatrix.Foe(3, 6, 0, -0.3, 0, 20, 0, 5);
        assertTrue(ThreatMatrix.score(coming, 0, 0) > ThreatMatrix.score(foe(4, 6, 0, 5), 0, 0));
    }

    @Test
    void oppositeFoesMakeASandwich() {
        assertTrue(ThreatMatrix.sandwiched(ThreatMatrix.rank(List.of(foe(1, 3, 0, 5), foe(2, -4, 0.5, 5)), 0, 0), 0, 0));
        assertFalse(ThreatMatrix.sandwiched(ThreatMatrix.rank(List.of(foe(1, 3, 0, 5), foe(2, 3, 2, 5)), 0, 0), 0, 0));
    }

    @Test
    void escapeLeavesAtRightAnglesToASandwich() {
        var foes = ThreatMatrix.rank(List.of(foe(1, 4, 0, 5), foe(2, -4, 0, 5)), 0, 0);
        ThreatMatrix.Escape e = ThreatMatrix.escape(foes, 0, 0, (x, z) -> true);
        assertEquals(0, e.x(), 1e-6);
        assertEquals(ThreatMatrix.ESCAPE_DISTANCE, Math.abs(e.z()), 1e-6);
    }

    @Test
    void blockedWaysAreNotChosen() {
        var foes = ThreatMatrix.rank(List.of(foe(1, 4, 0, 5), foe(2, -4, 0, 5)), 0, 0);
        ThreatMatrix.Escape e = ThreatMatrix.escape(foes, 0, 0, (x, z) -> z > -0.1);
        assertTrue(e.z() > 4.9);
        assertNull(ThreatMatrix.escape(foes, 0, 0, (x, z) -> false));
    }
}
