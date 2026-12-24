package dev.visudo.core.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class ChainPlannerTest {
    private static final ChainPlanner.Body TARGET = new ChainPlanner.Body(4.5, 0, 0.5, 0.6, 1.95, 2, 0, 0, false, 20);
    private static final ChainPlanner.Body SELF = new ChainPlanner.Body(-2.5, 0, 0.5, 0.6, 1.8, 20, 8, 20, true, 20);
    private static final ChainPlanner.Base NEAR = new ChainPlanner.Base(1, -1, 0);

    private static BlastGrid floor() {
        BlastGrid g = new BlastGrid(-8, -8, -8, 17);
        for (int x = -8; x <= 8; x++) {
            for (int z = -8; z <= 8; z++) g.set(x, -1, z, 1200, true);
        }
        return g;
    }

    @Test
    void openTargetNeedsOneStepWhenItKills() {
        ChainPlanner.Body weak = new ChainPlanner.Body(4.5, 0, 0.5, 0.6, 1.95, 0, 0, 0, false, 5);
        ChainPlanner.Plan p = ChainPlanner.plan(floor(), weak, SELF, List.of(new ChainPlanner.Base(3, -1, 0), NEAR), 3, 8, 2);
        assertEquals(1, p.steps().size());
        assertTrue(p.kills());
    }

    @Test
    void secondBlastUsesTheHoleInTheWall() {
        BlastGrid g = floor();
        for (int y = 0; y < 4; y++) {
            for (int z = -5; z <= 5; z++) g.set(2, y, z, 0.5f, true);
        }
        ChainPlanner.Plan one = ChainPlanner.plan(g, TARGET, SELF, List.of(NEAR), 1, 12, 2);
        ChainPlanner.Plan two = ChainPlanner.plan(g, TARGET, SELF, List.of(NEAR), 2, 12, 2);
        assertEquals(2, two.steps().size());
        assertTrue(two.steps().get(1).target() > two.steps().get(0).target() + 3, two.toString());
        assertTrue(two.target() > one.target() + 3);
    }

    @Test
    void neverExceedsTheSelfDamageLimit() {
        ChainPlanner.Body naked = new ChainPlanner.Body(0.5, 0, 0.5, 0.6, 1.8, 0, 0, 0, true, 20);
        assertTrue(ChainPlanner.plan(floor(), TARGET, naked, List.of(NEAR), 3, 4, 2).steps().isEmpty());
    }

    @Test
    void coveredBaseIsNotUsedUntilItIsOpen() {
        BlastGrid g = floor();
        g.set(1, 0, 0, 1200, true); // obsidian stays on top of the base
        assertTrue(ChainPlanner.plan(g, TARGET, SELF, List.of(NEAR), 2, 12, 2).steps().isEmpty());
    }
}
