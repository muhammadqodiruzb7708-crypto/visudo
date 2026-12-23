package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.visudo.core.MacePlan.Decision;
import dev.visudo.core.MacePlan.Input;
import dev.visudo.core.MacePlan.Item;
import dev.visudo.core.MacePlan.Mode;
import org.junit.Test;

public class MacePlanTest {
    private static Input in(Mode mode, boolean blocking, double dist, double fall, double vy, double ready, int sinceAxe) {
        return new Input(mode, true, true, true, blocking, dist, 3.0, fall, vy, ready, sinceAxe, 9.0, false);
    }

    @Test
    public void smashHitsAtOnceWhenFallingEnough() {
        Decision d = MacePlan.decide(in(Mode.SMASH, false, 2.5, 6.0, -1.0, 0.0, -1));
        assertEquals(Item.MACE, d.hold());
        assertTrue(d.attack());
        assertFalse(d.charge());
    }

    @Test
    public void smashDoesNotHitOnTheGroundUnlessAsked() {
        assertFalse(MacePlan.decide(in(Mode.SMASH, false, 2.0, 0.0, 0.0, 1.0, -1)).attack());
        Input g = new Input(Mode.SMASH, true, true, true, false, 2.0, 3.0, 0.0, 0.0, 1.0, -1, 9.0, true);
        assertTrue(MacePlan.decide(g).attack());
        Input notReady = new Input(Mode.SMASH, true, true, true, false, 2.0, 3.0, 0.0, 0.0, 0.5, -1, 9.0, true);
        assertFalse(MacePlan.decide(notReady).attack());
    }

    @Test
    public void nothingHappensOutOfReach() {
        Decision d = MacePlan.decide(in(Mode.SMASH, false, 5.0, 8.0, -1.0, 1.0, -1));
        assertEquals(Item.NONE, d.hold());
        assertFalse(d.attack());
    }

    @Test
    public void exactlyAtTheEdgeOfReachCounts() {
        assertTrue(MacePlan.decide(in(Mode.SMASH, false, 3.0, 4.0, -1.0, 1.0, -1)).attack());
        assertFalse(MacePlan.decide(in(Mode.SMASH, false, 3.01, 4.0, -1.0, 1.0, -1)).attack());
    }

    @Test
    public void smashNeedsMoreThanOneAndAHalfBlocks() {
        assertFalse(MacePlan.decide(in(Mode.SMASH, false, 2.0, 1.5, -0.5, 1.0, -1)).attack());
        assertTrue(MacePlan.decide(in(Mode.SMASH, false, 2.0, 1.51, -0.5, 1.0, -1)).attack());
    }

    @Test
    public void axeBreaksTheShieldFirstThenTheMaceTakesOver() {
        Decision first = MacePlan.decide(in(Mode.AXE, true, 2.0, 5.0, -1.0, 1.0, -1));
        assertEquals(Item.AXE, first.hold());
        assertTrue(first.attack());
        Decision waiting = MacePlan.decide(in(Mode.AXE, true, 2.0, 5.0, -1.0, 0.3, -1));
        assertEquals(Item.AXE, waiting.hold());
        assertFalse("the axe waits for its cooldown", waiting.attack());
        Decision after = MacePlan.decide(in(Mode.AXE, true, 2.0, 5.0, -1.0, 0.0, 2));
        assertEquals(Item.MACE, after.hold());
        assertTrue(after.attack());
    }

    @Test
    public void afterTheAxeTheMaceMayHitWithoutAFall() {
        Decision d = MacePlan.decide(in(Mode.AXE, false, 2.0, 0.0, 0.0, 1.0, 10));
        assertEquals(Item.MACE, d.hold());
        assertTrue(d.attack());
        assertFalse(MacePlan.decide(in(Mode.AXE, false, 2.0, 0.0, 0.0, 0.5, 10)).attack());
    }

    @Test
    public void theShieldWindowEnds() {
        Decision d = MacePlan.decide(in(Mode.AXE, true, 2.0, 0.0, 0.0, 1.0, MacePlan.SHIELD_DOWN_TICKS + 1));
        assertEquals(Item.AXE, d.hold());
    }

    @Test
    public void withoutAnAxeTheMaceIsUsedAnyway() {
        Input noAxe = new Input(Mode.AXE, true, false, true, true, 2.0, 3.0, 5.0, -1.0, 0.0, -1, 9.0, false);
        Decision d = MacePlan.decide(noAxe);
        assertEquals(Item.MACE, d.hold());
        assertTrue(d.attack());
    }

    @Test
    public void spearDiveStartsOnlyWhenFallingTowardsATargetInRange() {
        Decision d = MacePlan.decide(in(Mode.SPEAR, false, 7.0, 4.0, -0.8, 1.0, -1));
        assertEquals(Item.SPEAR, d.hold());
        assertTrue(d.charge());
        assertFalse(d.attack());
        assertFalse("standing still: no dive", MacePlan.decide(in(Mode.SPEAR, false, 7.0, 0.0, 0.0, 1.0, -1)).charge());
        assertFalse("too far: no dive", MacePlan.decide(in(Mode.SPEAR, false, 12.0, 4.0, -0.8, 1.0, -1)).charge());
        assertFalse("not in spear mode", MacePlan.decide(in(Mode.AXE, false, 7.0, 4.0, -0.8, 1.0, -1)).charge());
    }

    @Test
    public void spearDiveEndsWithTheMaceAtTheLastMoment() {
        Decision d = MacePlan.decide(in(Mode.SPEAR, false, 2.8, 6.0, -1.2, 0.0, -1));
        assertEquals(Item.MACE, d.hold());
        assertTrue(d.attack());
        assertFalse(d.charge());
    }

    @Test
    public void spearModeStillBreaksAShieldFirst() {
        Decision d = MacePlan.decide(in(Mode.SPEAR, true, 2.5, 6.0, -1.2, 1.0, -1));
        assertEquals(Item.AXE, d.hold());
        assertTrue(d.attack());
    }

    @Test
    public void noMaceNoSmash() {
        Input none = new Input(Mode.SMASH, false, true, true, false, 2.0, 3.0, 6.0, -1.0, 1.0, -1, 9.0, true);
        assertEquals(Item.NONE, MacePlan.decide(none).hold());
    }

    @Test
    public void modeTitlesRoundTrip() {
        for (Mode m : Mode.values()) assertEquals(m, Mode.ofTitle(m.title));
        assertEquals(Mode.SMASH, Mode.ofTitle("?"));
    }
}
