package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.CrystalPlan.Option;
import java.util.List;
import org.junit.Test;

public class BlastTest {
    @Test
    public void rawDamageFollowsTheGameFormula() {
        // distance 1, full exposure: impact = 11/12, (impact^2 + impact) / 2 * 84 + 1
        assertEquals(74.7917, Blast.raw(1.0, 1.0, 6.0), 1e-3);
        assertEquals(1.0, Blast.raw(1.0, 0.0, 6.0), 1e-9); // fully shielded: still 1
        assertEquals(0.0, Blast.raw(12.5, 1.0, 6.0), 1e-9); // out of range
        assertEquals(1.0, Blast.raw(12.0, 1.0, 6.0), 1e-9); // right at the edge: only the +1
        assertTrue(Blast.raw(2, 1, 6) < Blast.raw(1, 1, 6));
        assertTrue(Blast.raw(3, 0.5, 6) < Blast.raw(3, 1, 6));
        assertEquals(Blast.raw(3, 1, 6), Blast.raw(3, 5, 6), 1e-9); // exposure is clamped
    }

    @Test
    public void difficultyOnlyScalesPlayers() {
        assertEquals(10.0, Blast.scaleForDifficulty(10, 2, true), 1e-9);
        assertEquals(15.0, Blast.scaleForDifficulty(10, 3, true), 1e-9);
        assertEquals(6.0, Blast.scaleForDifficulty(10, 1, true), 1e-9);
        assertEquals(1.5, Blast.scaleForDifficulty(1, 1, true), 1e-9 + 0.5); // easy never exceeds the damage itself
        assertEquals(1.0, Blast.scaleForDifficulty(1, 1, true), 1e-9);
        assertEquals(0.0, Blast.scaleForDifficulty(10, 0, true), 1e-9);
        assertEquals(10.0, Blast.scaleForDifficulty(10, 3, false), 1e-9);
    }

    @Test
    public void armorAndProtection() {
        assertEquals(10.0, Blast.afterArmor(10, 0, 0), 1e-9);
        // full diamond (20 armor, 8 toughness) against 74.79: reduction is the floor of 4 points
        assertEquals(74.7917 * 0.84, Blast.afterArmor(74.7917, 20, 8), 1e-3);
        // small hits are cut more: 5 damage, 20 armor: min(20, 20 - 5/4) = 18.75 points
        assertEquals(5 * (1 - 18.75 / 25), Blast.afterArmor(5, 20, 8), 1e-9);
        assertEquals(10 * (1 - 16 / 25.0), Blast.afterProtection(10, 16), 1e-9);
        assertEquals(10 * (1 - 20 / 25.0), Blast.afterProtection(10, 40), 1e-9); // capped at 20
        assertEquals(10.0, Blast.afterProtection(10, -3), 1e-9);
    }

    @Test
    public void wholeChain() {
        double naked = Blast.toTarget(2, 1, 0, 0, 0, 3, true);
        double armored = Blast.toTarget(2, 1, 20, 8, 16, 3, true);
        assertTrue(naked > 60);
        assertTrue(armored < naked * 0.5);
        assertEquals(0.0, Blast.toTarget(13, 1, 0, 0, 0, 3, true), 1e-9);
        assertEquals(0.0, Blast.toTarget(2, 1, 0, 0, 0, 0, true), 1e-9); // peaceful
        assertTrue(Blast.toTarget(2, 1, 0, 0, 0, 3, false) < naked); // mobs are not scaled up
        assertEquals(0.75, Blast.exposure(3, 4), 1e-9);
        assertEquals(0.0, Blast.exposure(0, 0), 1e-9);
    }

    @Test
    public void bestOptionPrefersDamageAndSafety() {
        List<Option> opts = List.of(new Option(0, 8, 2), new Option(1, 12, 5), new Option(2, 12, 1), new Option(3, 3, 0));
        // option 3 is below the minimum; 2 beats 1 (same damage, less self damage) and 0
        assertEquals(2, CrystalPlan.best(opts, 5.0, 6.0, 20, 20));
        // a tight self limit removes 1: 2 still wins
        assertEquals(2, CrystalPlan.best(opts, 5.0, 3.0, 20, 20));
        // low health: nothing that could leave us at a heart or less
        assertEquals(-1, CrystalPlan.best(List.of(new Option(0, 8, 5)), 5.0, 6.0, 6.5, 20));
        assertEquals(-1, CrystalPlan.best(List.of(), 5.0, 6.0, 20, 20));
    }

    @Test
    public void aKillIsTakenEvenBelowTheMinimum() {
        List<Option> opts = List.of(new Option(0, 3, 0));
        assertEquals(-1, CrystalPlan.best(opts, 5.0, 6.0, 20, 10));
        assertEquals(0, CrystalPlan.best(opts, 5.0, 6.0, 20, 3)); // it kills
        // a kill beats a bigger hit that does not kill
        assertEquals(1, CrystalPlan.best(List.of(new Option(0, 9, 0), new Option(1, 10, 2)), 2.0, 6.0, 20, 10));
        // but never at the price of the limits
        assertEquals(-1, CrystalPlan.best(List.of(new Option(0, 30, 9)), 5.0, 6.0, 20, 10));
    }

    @Test
    public void facePlaceLowersTheBarForWeakTargets() {
        assertEquals(5.0, CrystalPlan.minDamage(5.0, 6.0, 12), 1e-9);
        assertEquals(1.0, CrystalPlan.minDamage(5.0, 6.0, 6), 1e-9);
        assertEquals(5.0, CrystalPlan.minDamage(5.0, 0.0, 2), 1e-9); // face place off
        assertEquals(0.5, CrystalPlan.minDamage(0.5, 6.0, 3), 1e-9); // never raised
    }
}
