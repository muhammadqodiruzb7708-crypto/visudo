package dev.visudo.army;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import dev.visudo.army.Scheduler.Assignment;
import dev.visudo.army.Scheduler.Job;
import dev.visudo.army.Scheduler.Mission;
import dev.visudo.army.Scheduler.MissionStatus;
import dev.visudo.army.Scheduler.Result;
import dev.visudo.army.Scheduler.Status;
import dev.visudo.army.Scheduler.UnitView;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SchedulerTest {
    private static UnitView worker(String id, double x, double z, boolean free) {
        return new UnitView(id, Role.WORKER, x, 64, z, free);
    }

    private static UnitView unit(String id, Role r, boolean free) {
        return new UnitView(id, r, 0, 64, 0, free);
    }

    private static Plan twoStage(int parts) {
        Box area = new Box(0, 60, 0, 7, 62, 3);
        return new Plan("t", List.of(
            JobSpec.mine("clear", "clear", area, Shape.SOLID, parts, List.of()),
            JobSpec.build("build", "build", area, Shape.SOLID, "minecraft:stone", parts, List.of("clear"))));
    }

    private static Job byKey(Mission m, String key) {
        for (Job j : m.jobs()) if (j.key.equals(key)) return j;
        throw new AssertionError("no job " + key);
    }

    @Test
    public void dependentJobWaitsForEveryPartOfItsDependency() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission m = s.submit(twoStage(2), 0, 0);
        assertEquals(4, m.jobs().size());
        List<UnitView> units = List.of(worker("u1", 0, 0, true), worker("u2", 7, 0, true));
        Scheduler.TickResult r = s.tick(1, units);
        assertEquals(2, r.assignments().size());
        for (Assignment a : r.assignments()) assertTrue(a.job().spec.kind() == Kind.MINE);
        // one part done: the build is still blocked
        s.report(byKey(m, "clear#1").id, Result.DONE, "", 5);
        r = s.tick(6, List.of(worker("u1", 0, 0, true), worker("u2", 7, 0, false)));
        assertTrue(r.assignments().isEmpty());
        s.report(byKey(m, "clear#2").id, Result.DONE, "", 7);
        r = s.tick(8, List.of(worker("u1", 0, 0, true), worker("u2", 7, 0, true)));
        assertEquals(2, r.assignments().size());
        for (Assignment a : r.assignments()) assertEquals(Kind.BUILD, a.job().spec.kind());
    }

    @Test
    public void nearestFreeUnitGetsTheJob() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        s.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(100, 60, 100, 103, 62, 103), Shape.SOLID, 1, List.of()))), 0, 0);
        Scheduler.TickResult r = s.tick(1, List.of(worker("far", 0, 0, true), worker("near", 98, 99, true), worker("busy", 101, 101, false)));
        assertEquals(1, r.assignments().size());
        assertEquals("near", r.assignments().get(0).unitId());
    }

    @Test
    public void failedJobIsRetriedOnADifferentUnit() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission m = s.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of()))), 0, 0);
        List<UnitView> both = List.of(worker("w1", 0, 0, true), worker("w2", 50, 50, true));
        Assignment first = s.tick(1, both).assignments().get(0);
        assertEquals("w1", first.unitId());
        s.report(first.job().id, Result.FAILED, "yo'l yo'q", 2);
        assertEquals(Status.PENDING, first.job().status());
        Assignment second = s.tick(3, both).assignments().get(0);
        assertEquals("w2", second.unitId());
        assertEquals(2, second.job().attempts());
        s.report(second.job().id, Result.DONE, "", 9);
        s.tick(10, both);
        assertEquals(MissionStatus.DONE, m.status());
    }

    @Test
    public void retrySameUnitWhenItIsTheOnlyOne() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        s.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of()))), 0, 0);
        List<UnitView> one = List.of(worker("w1", 0, 0, true));
        Assignment a = s.tick(1, one).assignments().get(0);
        s.report(a.job().id, Result.FAILED, "x", 2);
        assertEquals("w1", s.tick(3, one).assignments().get(0).unitId());
    }

    @Test
    public void jobFailsForGoodAfterTheLastAttemptAndDependentsAreSkipped() {
        Scheduler s = new Scheduler(new Scheduler.Config(2, 0, 0));
        Mission m = s.submit(twoStage(1), 0, 0);
        List<UnitView> units = List.of(worker("w1", 0, 0, true));
        Job clear = byKey(m, "clear");
        for (int i = 0; i < 2; i++) {
            Assignment a = s.tick(1 + i * 2, units).assignments().get(0);
            s.report(a.job().id, Result.FAILED, "x", 2 + i * 2);
        }
        s.tick(10, units);
        assertEquals(Status.FAILED, clear.status());
        assertEquals(Status.SKIPPED, byKey(m, "build").status());
        assertEquals(MissionStatus.FAILED, m.status());
    }

    @Test
    public void fatalFailureIsNotRetried() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission m = s.submit(new Plan("t", List.of(JobSpec.build("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, "minecraft:stone", 1, List.of()))), 0, 0);
        List<UnitView> units = List.of(worker("w1", 0, 0, true), worker("w2", 5, 5, true));
        Assignment a = s.tick(1, units).assignments().get(0);
        s.report(a.job().id, Result.FATAL, "blok yo'q", 2);
        assertEquals(Status.FAILED, a.job().status());
        s.tick(3, units);
        assertEquals(MissionStatus.FAILED, m.status());
        assertEquals("blok yo'q", a.job().note());
    }

    @Test
    public void lostUnitPutsTheJobBackWithoutCostingAnAttempt() {
        Scheduler s = new Scheduler(new Scheduler.Config(1, 0, 0));
        Mission m = s.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of()))), 0, 0);
        Assignment a = s.tick(1, List.of(worker("w1", 0, 0, true), worker("w2", 9, 9, true))).assignments().get(0);
        assertEquals("w1", a.unitId());
        // w1 is gone from the list: it died
        Scheduler.TickResult r = s.tick(2, List.of(worker("w2", 9, 9, true)));
        assertEquals(1, r.assignments().size());
        assertEquals("w2", r.assignments().get(0).unitId());
        assertEquals(1, a.job().attempts());
        assertEquals(MissionStatus.RUNNING, m.status());
    }

    @Test
    public void releasedJobGoesBackAndKeepsItsAttempts() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        s.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of()))), 0, 0);
        Assignment a = s.tick(1, List.of(worker("w1", 0, 0, true))).assignments().get(0);
        s.report(a.job().id, Result.RELEASED, "", 2);
        assertEquals(Status.PENDING, a.job().status());
        assertEquals(0, a.job().attempts());
    }

    @Test
    public void fallbackRoleOnlyAfterAFailure() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        s.submit(new Plan("t", List.of(JobSpec.go("a", "a", Kind.ATTACK_MOVE, Role.ARCHER, 10, 64, 10, 1, List.of()))), 0, 0);
        // only a soldier is free: the archer job waits
        Scheduler.TickResult r = s.tick(1, List.of(unit("sol", Role.SOLDIER, true)));
        assertTrue(r.assignments().isEmpty());
        // an archer fails, then the soldier may take over
        Assignment a = s.tick(2, List.of(unit("arc", Role.ARCHER, true))).assignments().get(0);
        s.report(a.job().id, Result.FAILED, "x", 3);
        r = s.tick(4, List.of(unit("arc", Role.ARCHER, false), unit("sol", Role.SOLDIER, true)));
        assertEquals("sol", r.assignments().get(0).unitId());
    }

    @Test
    public void workersDoNotTakeCombatJobsAndMaxUnitsLimitsParallelism() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        s.submit(new Plan("t", List.of(JobSpec.go("g", "g", Kind.GUARD, null, 0, 64, 0, 1, List.of()))), 0, 0);
        assertTrue(s.tick(1, List.of(worker("w", 0, 0, true))).assignments().isEmpty());
        Scheduler t = new Scheduler(Scheduler.Config.defaults());
        t.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(0, 60, 0, 5, 60, 5), Shape.SOLID, 4, List.of()))), 0, 2);
        List<UnitView> ws = List.of(worker("a", 0, 0, true), worker("b", 1, 0, true), worker("c", 2, 0, true), worker("d", 3, 0, true));
        assertEquals(2, t.tick(1, ws).assignments().size());
    }

    @Test
    public void cancelFreesTheUnitsAndEndsTheMission() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission m = s.submit(twoStage(1), 0, 0);
        s.tick(1, List.of(worker("w", 0, 0, true)));
        List<String> freed = s.cancel(m.id, 2);
        assertEquals(List.of("w"), freed);
        assertEquals(MissionStatus.CANCELLED, m.status());
        for (Job j : m.jobs()) assertEquals(Status.CANCELLED, j.status());
        assertTrue(s.tick(3, List.of(worker("w", 0, 0, true))).assignments().isEmpty());
    }

    @Test
    public void reviewerAddsRepairJobsOnlyForTheAllowedNumberOfRounds() {
        Scheduler s = new Scheduler(new Scheduler.Config(3, 2, 0));
        List<Integer> calls = new ArrayList<>();
        s.setReviewer(m -> {
            calls.add(m.id);
            return List.of(JobSpec.build("fix", "fix", new Box(0, 60, 0, 0, 60, 0), Shape.SOLID, "minecraft:stone", 1, List.of()));
        });
        Mission m = s.submit(new Plan("t", List.of(JobSpec.build("a", "a", new Box(0, 60, 0, 3, 60, 0), Shape.SOLID, "minecraft:stone", 1, List.of()))), 0, 0);
        List<UnitView> units = List.of(worker("w", 0, 0, true));
        long t = 1;
        for (int guard = 0; guard < 20 && m.status() == MissionStatus.RUNNING; guard++) {
            for (Assignment a : s.tick(t++, units).assignments()) s.report(a.job().id, Result.DONE, "", t++);
        }
        assertEquals(MissionStatus.DONE, m.status());
        assertEquals(2, calls.size()); // two rounds of repairs, then the reviewer is not asked again
        assertEquals(2, m.reviewRounds());
        assertEquals(3, m.jobs().size());
        assertEquals("t1:fix", m.jobs().get(1).key);
    }

    @Test
    public void partialWhenSomeJobsFail() {
        Scheduler s = new Scheduler(new Scheduler.Config(1, 0, 0));
        Mission m = s.submit(new Plan("t", List.of(
            JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of()),
            JobSpec.mine("b", "b", new Box(5, 60, 5, 6, 60, 6), Shape.SOLID, 1, List.of()))), 0, 0);
        List<UnitView> units = List.of(worker("w1", 0, 0, true), worker("w2", 5, 5, true));
        List<Assignment> as = s.tick(1, units).assignments();
        s.report(as.get(0).job().id, Result.DONE, "", 2);
        s.report(as.get(1).job().id, Result.FAILED, "x", 2);
        s.tick(3, units);
        assertEquals(MissionStatus.PARTIAL, m.status());
    }

    @Test
    public void aCycleThatSlippedInDoesNotHangTheMission() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission m = s.submit(new Plan("t", List.of(
            JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of("b")),
            JobSpec.mine("b", "b", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of("a")))), 0, 0);
        s.tick(1, List.of(worker("w", 0, 0, true)));
        assertEquals(MissionStatus.FAILED, m.status());
    }

    @Test
    public void timeoutFailsARunningJob() {
        Scheduler s = new Scheduler(new Scheduler.Config(1, 0, 100));
        Mission m = s.submit(new Plan("t", List.of(JobSpec.mine("a", "a", new Box(0, 60, 0, 1, 60, 1), Shape.SOLID, 1, List.of()))), 0, 0);
        List<UnitView> units = List.of(worker("w", 0, 0, true));
        s.tick(1, units);
        Scheduler.TickResult r = s.tick(200, units);
        assertEquals(List.of("w"), r.releases());
        assertEquals(MissionStatus.FAILED, m.status());
    }

    @Test
    public void movementJobsSpreadTheirUnitsAndReportsForIdleJobsAreIgnored() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission m = s.submit(new Plan("t", List.of(JobSpec.go("a", "a", Kind.MOVE, null, 10, 64, 10, 3, List.of()))), 0, 0);
        assertEquals(3, m.jobs().size());
        assertTrue(m.jobs().get(0).ax != m.jobs().get(1).ax || m.jobs().get(0).az != m.jobs().get(1).az);
        s.report(m.jobs().get(0).id, Result.DONE, "", 1); // not running yet: ignored
        assertEquals(Status.PENDING, m.jobs().get(0).status());
        assertNull(m.jobs().get(0).unit());
    }

    @Test
    public void pruneForgetsOldFinishedMissionsOnly() {
        Scheduler s = new Scheduler(Scheduler.Config.defaults());
        Mission a = s.submit(twoStage(1), 0, 0);
        s.submit(twoStage(1), 0, 0);
        s.cancel(a.id, 1);
        s.prune(0);
        assertEquals(1, s.missions().size());
    }
}
