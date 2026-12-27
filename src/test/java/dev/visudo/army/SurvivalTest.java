package dev.visudo.army;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import dev.visudo.army.Survival.Act;
import dev.visudo.army.Survival.Goal;
import dev.visudo.army.Survival.Kit;
import dev.visudo.army.Survival.Recipe;
import java.util.List;
import org.junit.Test;

public class SurvivalTest {
    @Test
    public void emptyHandedStartsWithWood() {
        assertEquals(Act.WOOD, Survival.decide(Goal.AUTO, new Kit(), false));
        assertEquals(Act.WOOD, Survival.decide(Goal.AUTO, new Kit(), true));
    }

    @Test
    public void logsBecomePlanksThenATable() {
        Kit k = new Kit();
        k.log = 1;
        assertEquals(Act.CRAFT, Survival.decide(Goal.AUTO, k, false));
        assertEquals(Survival.PLANK, Survival.nextCraft(k, false));
        Survival.apply(k, Survival.PLANK);
        assertEquals(4, k.plank);
        assertEquals("crafting_table", Survival.nextCraft(k, false).out());
        Survival.apply(k, Survival.nextCraft(k, false));
        assertEquals(1, k.tableItems);
        assertEquals(Act.PLACE_TABLE, Survival.decide(Goal.AUTO, k, false));
    }

    @Test
    public void toolsNeedTheTableNearby() {
        Kit k = new Kit();
        k.hasTable = true;
        k.plank = 12;
        k.stick = 5;
        assertEquals(Act.GO_TABLE, Survival.decide(Goal.AUTO, k, false));
        k.tableNear = true;
        assertEquals(Act.CRAFT, Survival.decide(Goal.AUTO, k, false));
        assertEquals("wooden_pickaxe", Survival.nextCraft(k, false).out());
        assertEquals("wooden_sword", Survival.nextCraft(k, true).out());
    }

    @Test
    public void stoneComesAfterAWoodenPickaxe() {
        Kit k = new Kit();
        k.hasTable = true;
        k.tableNear = true;
        k.pick = 1;
        k.axe = 1;
        k.sword = 1;
        k.plank = 10;
        k.stick = 5;
        assertEquals(Act.STONE, Survival.decide(Goal.AUTO, k, false));
        k.cobble = 8;
        assertEquals("stone_pickaxe", Survival.nextCraft(k, false).out());
    }

    @Test
    public void noRecipeSpendsWhatItDoesNotHave() {
        Kit k = new Kit();
        k.plank = 2;
        k.hasTable = true;
        k.tableNear = true;
        Recipe r = Survival.nextCraft(k, false);
        assertNull(r == null ? null : Survival.affordable(k, r) ? null : r);
    }

    @Test
    public void goalsStayWithTheirResource() {
        Kit k = new Kit();
        k.hasTable = true;
        k.tableNear = true;
        k.pick = 1;
        k.axe = 1;
        k.sword = 1;
        k.plank = 10;
        k.stick = 5;
        k.log = 4;
        assertEquals(Act.WOOD, Survival.decide(Goal.WOOD, k, false));
        assertEquals(Act.STONE, Survival.decide(Goal.STONE, k, false));
        assertEquals(Act.EXPLORE, Survival.decide(Goal.EXPLORE, k, false));
    }

    @Test
    public void rawIronGoesToTheFurnaceWithFuel() {
        Kit k = new Kit();
        k.hasTable = true;
        k.tableNear = true;
        k.hasFurnace = true;
        k.pick = 2;
        k.axe = 2;
        k.sword = 2;
        k.cobble = 3;
        k.stick = 5;
        k.plank = 6;
        k.rawIron = 3;
        assertEquals(Act.GO_FURNACE, Survival.decide(Goal.AUTO, k, false));
        k.furnaceNear = true;
        assertEquals(Act.SMELT, Survival.decide(Goal.AUTO, k, false));
        k.plank = 0;
        k.log = 0;
        k.coal = 0;
        assertEquals(Act.WOOD, Survival.decide(Goal.AUTO, k, false));
        assertEquals("coal", Survival.fuelToUse(withCoal(k)));
    }

    private static Kit withCoal(Kit k) {
        Kit c = k.copy();
        c.coal = 1;
        return c;
    }

    @Test
    public void milestonesFollowTheLadder() {
        Kit k = new Kit();
        assertTrue(Survival.milestones(k).isEmpty());
        k.log = 2;
        k.hasTable = true;
        k.pick = 2;
        k.cobble = 1;
        List<String> m = Survival.milestones(k);
        assertTrue(m.containsAll(List.of("wood", "table", "wood_tools", "stone", "stone_tools")));
        assertTrue(!m.contains("furnace"));
    }

    /** Plays the whole game on paper: every gather step brings one item, smelting burns fuel. It must end with iron tools and armour. */
    @Test
    public void aFullGameEndsInIronGear() {
        for (boolean fighter : new boolean[] {false, true}) {
            Kit k = new Kit();
            int fuelBuf = 0;
            int steps = 0;
            int logsMined = 0, cobbleMined = 0, ironMined = 0;
            boolean done = false;
            while (steps++ < 4000) {
                Act a = Survival.decide(Goal.AUTO, k, fighter);
                switch (a) {
                    case WOOD -> { k.log++; logsMined++; }
                    case STONE -> { k.cobble++; cobbleMined++; }
                    case IRON -> { k.rawIron++; ironMined++; }
                    case CRAFT -> {
                        Recipe r = Survival.nextCraft(k, fighter);
                        assertNotNull(r);
                        assertTrue("affordable " + r.out(), Survival.affordable(k, r));
                        Survival.apply(k, r);
                    }
                    case PLACE_TABLE -> { k.tableItems--; k.hasTable = true; k.tableNear = true; }
                    case PLACE_FURNACE -> { k.furnaceItems--; k.hasFurnace = true; k.furnaceNear = true; }
                    case GO_TABLE -> k.tableNear = true;
                    case GO_FURNACE -> k.furnaceNear = true;
                    case SMELT -> {
                        if (fuelBuf == 0) {
                            String f = Survival.fuelToUse(k);
                            assertNotNull(f);
                            Survival.apply(k, new Recipe("none", 0, java.util.Map.of(f, 1), false));
                            fuelBuf = Survival.fuelValue(f);
                        }
                        fuelBuf--;
                        k.rawIron--;
                        k.iron++;
                    }
                    case EXPLORE -> done = true;
                }
                assertTrue("no negative counts", k.log >= 0 && k.plank >= 0 && k.stick >= 0 && k.cobble >= 0 && k.iron >= 0 && k.rawIron >= 0);
                if (done) break;
            }
            assertTrue("finished (fighter=" + fighter + ")", done);
            assertEquals(3, k.pick);
            assertEquals(3, k.sword);
            assertEquals(3, k.axe);
            assertEquals(4, k.armorPieces());
            assertTrue("wood used is sane: " + logsMined, logsMined < 40);
            assertTrue("stone used is sane: " + cobbleMined, cobbleMined < 60);
            assertTrue("iron mined is just enough: " + ironMined, ironMined <= 40);
        }
    }

    /** Birinchi temir cho'kichga ketadi, ruda bittalab emas, yetarlicha yig'ilgach eritiladi. */
    @Test
    public void firstIronGoesToThePickaxe() {
        Kit k = new Kit();
        k.hasTable = k.tableNear = k.hasFurnace = true;
        k.pick = k.axe = k.sword = 2;
        k.cobble = 3;
        k.stick = 5;
        k.plank = 6;
        k.rawIron = 1;
        assertEquals(Act.IRON, Survival.decide(Goal.AUTO, k, false));
        k.rawIron = 3;
        assertEquals(Act.GO_FURNACE, Survival.decide(Goal.AUTO, k, false));
        k.furnaceNear = true;
        k.rawIron = 1;
        k.iron = 2;
        assertEquals(Act.SMELT, Survival.decide(Goal.AUTO, k, false));
        k.rawIron = 0;
        k.iron = 3;
        assertEquals("iron_pickaxe", Survival.nextCraft(k, false).out());
    }

    /** Temirdan biror narsa yasagan bot "temirga yetgan" hisoblanadi, quymasi qolmagan bo'lsa ham. */
    @Test
    public void ironMilestoneStaysAfterCrafting() {
        Kit k = new Kit();
        k.pick = 2;
        k.sword = 3;
        assertTrue(Survival.milestones(k).contains("iron"));
    }
}
