package dev.visudo.core.build;

import static dev.visudo.core.build.BuildPlanner.ANY;
import static dev.visudo.core.build.BuildPlanner.DOWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.visudo.core.build.BuildPlanner.Pos;
import dev.visudo.core.build.BuildPlanner.Target;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BuildPlannerTest {
    private static final BuildPlanner.Ground FLOOR = (x, y, z) -> y < 0;

    /** Har qadam qo'yilayotgan paytda tayanchga ega ekanini tekshiradi. */
    private static void valid(List<Target> targets, BuildPlanner.Plan plan) {
        Set<Pos> solid = new HashSet<>();
        for (var step : plan.places()) {
            int mask = targets.stream().filter(t -> t.pos().equals(step.pos())).mapToInt(Target::supports).findFirst().orElse(ANY);
            boolean ok = false;
            for (int d = 0; d < 6; d++) {
                Pos n = step.pos().offset(d);
                ok |= (mask & 1 << d) != 0 && (solid.contains(n) || n.y() < 0);
            }
            assertTrue(ok, "tayanchsiz qadam " + step);
            assertTrue(solid.add(step.pos()), "ikki marta qo'yildi " + step);
        }
    }

    @Test
    void towerIsBuiltBottomUp() {
        List<Target> t = new ArrayList<>();
        for (int y = 4; y >= 0; y--) t.add(new Target(new Pos(0, y, 0), ANY));
        var plan = BuildPlanner.plan(t, FLOOR);
        valid(t, plan);
        assertEquals(0, plan.places().get(0).pos().y());
        assertTrue(plan.removals().isEmpty());
    }

    @Test
    void floatingBlockGetsTemporaryScaffoldRemovedTopDown() {
        List<Target> t = List.of(new Target(new Pos(0, 3, 0), ANY));
        var plan = BuildPlanner.plan(t, FLOOR);
        valid(t, plan);
        assertEquals(3, plan.removals().size());
        assertEquals(new Pos(0, 2, 0), plan.removals().get(0));
        assertEquals(new Pos(0, 3, 0), plan.places().get(3).pos());
    }

    @Test
    void overhangNeedsNoScaffoldAndGravityNeedsBlockBelow() {
        List<Target> t = new ArrayList<>(List.of(new Target(new Pos(0, 0, 0), ANY), new Target(new Pos(0, 1, 0), ANY),
            new Target(new Pos(1, 1, 0), ANY)));
        assertTrue(BuildPlanner.plan(t, FLOOR).removals().isEmpty());
        t.add(new Target(new Pos(1, 2, 0), DOWN));
        t.add(new Target(new Pos(3, 2, 0), DOWN));
        var plan = BuildPlanner.plan(t, FLOOR);
        valid(t, plan);
        assertEquals(2, plan.removals().size());
    }

    @Test
    void impossibleBlockIsReportedNotLooped() {
        var plan = BuildPlanner.plan(List.of(new Target(new Pos(0, 5, 0), ANY)), (x, y, z) -> false);
        assertEquals(List.of(new Pos(0, 5, 0)), plan.unreachable());
    }
}
