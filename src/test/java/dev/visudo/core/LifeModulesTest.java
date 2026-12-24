package dev.visudo.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.visudo.core.FishingPlan.Action;
import org.junit.Test;

public class LifeModulesTest {
    @Test
    public void rodIsCastThenReeledOnABiteWithAPauseInBetween() {
        FishingPlan plan = new FishingPlan();
        assertEquals(Action.CAST, plan.tick(false, false, false, true, 3));
        for (int i = 0; i < 3; i++) assertEquals(Action.WAIT, plan.tick(true, true, false, true, 3));
        assertEquals(Action.REEL, plan.tick(true, true, false, true, 3));
    }

    @Test
    public void quietBobberWaitsAndNoRecastMeansNoCast() {
        FishingPlan plan = new FishingPlan();
        for (int i = 0; i < 100; i++) assertEquals(Action.WAIT, plan.tick(true, false, false, true, 5));
        assertEquals(Action.WAIT, plan.tick(false, false, false, false, 5));
    }

    @Test
    public void bobberStuckOnLandIsReeled() {
        FishingPlan plan = new FishingPlan();
        for (int i = 1; i < FishingPlan.STUCK_TICKS; i++) assertEquals(Action.WAIT, plan.tick(true, false, true, true, 5));
        assertEquals(Action.REEL, plan.tick(true, false, true, true, 5));
    }

    @Test
    public void cooldownEnds() {
        Cooldowns<Integer> c = new Cooldowns<>();
        c.start(7, 100, 20);
        assertTrue(c.active(7, 119));
        assertFalse(c.active(7, 120));
        assertFalse(c.active(8, 0));
    }

    @Test
    public void spawnRisk() {
        assertEquals(SpawnRisk.ALWAYS, SpawnRisk.of(0, 0));
        assertEquals(SpawnRisk.NIGHT, SpawnRisk.of(0, 15));
        assertEquals(SpawnRisk.SAFE, SpawnRisk.of(1, 0));
    }

    @Test
    public void wornToolIsSwappedForTheSafestSlot() {
        assertTrue(ToolWear.low(10, 10));
        assertFalse(ToolWear.low(11, 10));
        assertFalse(ToolWear.low(ToolWear.NO_WEAR, 100));
        assertEquals(2, ToolWear.safeSlot(new int[] {3, ToolWear.NO_WEAR, ToolWear.EMPTY}, 10));
        assertEquals(1, ToolWear.safeSlot(new int[] {3, ToolWear.NO_WEAR, 500}, 10));
        assertEquals(2, ToolWear.safeSlot(new int[] {3, 40, 500}, 10));
        assertEquals(-1, ToolWear.safeSlot(new int[] {3, 4}, 10));
    }
}
