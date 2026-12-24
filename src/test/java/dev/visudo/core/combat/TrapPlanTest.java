package dev.visudo.core.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class TrapPlanTest {
    private static TrapPlan.Action a(TrapPlan.Kind k, int x, int y, int z) {
        return new TrapPlan.Action(k, x, y, z);
    }

    @Test
    void standingTargetGetsOneWebAndADrop() {
        assertEquals(List.of(a(TrapPlan.Kind.WEB, 2, 64, -3), a(TrapPlan.Kind.DROP, 2, 66, -3)),
            TrapPlan.plan(2.5, 64, -2.5, 0, 0.01, true, true, true));
    }

    @Test
    void runningTargetIsMetAhead() {
        List<TrapPlan.Action> plan = TrapPlan.plan(0.5, 64, 0.5, -0.25, 0.05, true, true, false);
        assertEquals(List.of(a(TrapPlan.Kind.WEB, -1, 64, 0), a(TrapPlan.Kind.WEB, 0, 64, 0),
            a(TrapPlan.Kind.WALL, -2, 64, 0), a(TrapPlan.Kind.WALL, -2, 65, 0)), plan);
    }

    @Test
    void switchedOffKindsAreSkipped() {
        assertEquals(List.of(), TrapPlan.plan(0, 0, 0, 0.3, 0, false, false, false));
    }
}
