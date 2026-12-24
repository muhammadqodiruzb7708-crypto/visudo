package dev.visudo.core.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.visudo.core.combat.CombatAdvice.Mode;
import dev.visudo.core.combat.CombatAdvice.Situation;
import org.junit.jupiter.api.Test;

class CombatAdviceTest {
    private static Situation s(double health, int totems, int pearls, boolean shield, boolean ready, double enemy, double dist, boolean hazard) {
        return new Situation(health, totems, pearls, shield, ready, enemy, dist, hazard);
    }

    @Test
    void fireBeatsEverything() {
        assertEquals(Mode.DISENGAGE, CombatAdvice.advise(s(20, 1, 0, true, true, 2, 1, true)).mode());
    }

    @Test
    void lowHealthWithoutTotemWithPearlLeaves() {
        assertEquals(Mode.DISENGAGE, CombatAdvice.advise(s(5, 0, 2, false, false, 20, 2, false)).mode());
        // with a totem the same situation is handled by distance instead
        assertEquals(Mode.KITE_HEAL, CombatAdvice.advise(s(5, 1, 2, false, false, 20, 2, false)).mode());
    }

    @Test
    void shieldWithAxeReadyIsTheShieldBreak() {
        assertEquals(Mode.SHIELD_BREAK, CombatAdvice.advise(s(15, 0, 0, true, true, 18, 2.5, false)).mode());
        assertEquals(Mode.KITE_HEAL, CombatAdvice.advise(s(15, 0, 0, true, false, 18, 2.5, false)).mode());
    }

    @Test
    void weakEnemyAtDistanceGetsATrap() {
        assertEquals(Mode.TRAP, CombatAdvice.advise(s(15, 0, 0, false, false, 4, 6, false)).mode());
    }

    @Test
    void farEnemyMeansHold() {
        assertEquals(Mode.HOLD, CombatAdvice.advise(s(20, 0, 0, false, false, 20, 14, false)).mode());
    }

    @Test
    void healthDecidesRushOrKite() {
        assertEquals(Mode.RUSH, CombatAdvice.advise(s(18, 0, 0, false, false, 12, 3, false)).mode());
        assertEquals(Mode.KITE_HEAL, CombatAdvice.advise(s(9, 0, 0, false, false, 12, 3, false)).mode());
    }
}
