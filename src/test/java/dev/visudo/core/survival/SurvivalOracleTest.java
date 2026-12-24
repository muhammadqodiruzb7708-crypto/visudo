package dev.visudo.core.survival;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.visudo.core.survival.SurvivalOracle.Action;
import dev.visudo.core.survival.SurvivalOracle.State;
import org.junit.jupiter.api.Test;

class SurvivalOracleTest {
    @Test
    void hungryWithFoodEats() {
        var r = SurvivalOracle.plan(new State(20, 3, false, 0, true, false), 400, 7, 8);
        assertEquals(Action.EAT, r.best());
    }

    @Test
    void nightAttackWithoutShelterBuildsOne() {
        var r = SurvivalOracle.plan(new State(4, 10, true, 3, false, false), 400, 7, 8);
        assertEquals(Action.SHELTER, r.best(), java.util.Arrays.toString(r.values()));
    }

    @Test
    void cannotEatWithoutFood() {
        var r = SurvivalOracle.plan(new State(20, 10, false, 0, false, false), 200, 1, 8);
        assertEquals(Double.NEGATIVE_INFINITY, r.values()[Action.EAT.ordinal()]);
        assertNotEquals(Action.EAT, r.best());
    }

    @Test
    void sameSeedSameAnswer() {
        State s = new State(12, 8, true, 2, true, false);
        assertEquals(SurvivalOracle.plan(s, 300, 42, 8).best(), SurvivalOracle.plan(s, 300, 42, 8).best());
    }

    @Test
    void deadEndsAtTheBottom() {
        assertEquals(SurvivalOracle.value(new State(0, 20, false, 0, true, true)), -100, 1e-9);
        assertTrue(SurvivalOracle.value(new State(20, 20, false, 0, true, true)) > SurvivalOracle.value(new State(10, 20, false, 0, true, true)));
    }
}
