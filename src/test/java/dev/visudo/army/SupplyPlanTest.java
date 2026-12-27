package dev.visudo.army;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import dev.visudo.army.SupplyPlan.Kind;
import dev.visudo.army.SupplyPlan.Recipe;
import dev.visudo.army.SupplyPlan.Step;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SupplyPlanTest {
    private static final List<String> PLANKS = List.of("oak_planks", "birch_planks");

    private static SupplyPlan plan() {
        return new SupplyPlan(List.of(
            new Recipe("oak_planks", 4, List.of(List.of("oak_log")), false),
            new Recipe("birch_planks", 4, List.of(List.of("birch_log")), false),
            new Recipe("oak_door", 3, Collections.nCopies(6, List.of("oak_planks")), false),
            new Recipe("crafting_table", 1, Collections.nCopies(4, PLANKS), false),
            new Recipe("glass", 1, List.of(List.of("sand")), true),
            new Recipe("iron_ingot", 1, List.of(List.of("raw_iron")), true),
            new Recipe("iron_block", 1, Collections.nCopies(9, List.of("iron_ingot")), false),
            new Recipe("iron_ingot", 9, List.of(List.of("iron_block")), false),
            new Recipe("elytra_box", 1, List.of(List.of("elytra")), false)),
            Map.of("oak_log", 4.0, "birch_log", 4.5, "sand", 2.0, "raw_iron", 10.0));
    }

    /** Qadamlarni bajarib ko'radi: hech bir qadam yo'q narsani sarflamasligi kerak. */
    private static Map<String, Integer> run(List<Step> steps, Map<String, Integer> stock) {
        Map<String, Integer> have = new HashMap<>(stock);
        for (Step s : steps) {
            s.uses().forEach((k, n) -> {
                assertTrue(s + " uchun yetmaydi: " + have, have.getOrDefault(k, 0) >= n);
                have.merge(k, -n, Integer::sum);
            });
            have.merge(s.item(), s.amount(), Integer::sum);
        }
        return have;
    }

    @Test
    public void doorsNeedOneTripForLogs() {
        List<Step> steps = plan().plan("oak_door", 4, Map.of());
        assertEquals(new Step(Kind.GATHER, "oak_log", 3, Map.of()), steps.get(0)); // 12 taxta
        assertEquals(6, (int) run(steps, Map.of()).get("oak_door"));
        assertEquals(1, steps.stream().filter(s -> s.kind() == Kind.GATHER).count());
    }

    @Test
    public void glassNeedsSandAndFuel() {
        List<Step> steps = plan().plan("glass", 10, Map.of());
        assertEquals(10, (int) run(steps, Map.of()).get("glass"));
        assertTrue(steps.contains(new Step(Kind.GATHER, "sand", 10, Map.of())));
        assertTrue(steps.stream().anyMatch(s -> s.kind() == Kind.GATHER && s.item().equals("oak_log") && s.amount() == 7));
    }

    @Test
    public void loopsBetweenIngotAndBlockEnd() {
        List<Step> steps = plan().plan("iron_block", 1, Map.of("iron_ingot", 4));
        assertEquals(1, (int) run(steps, Map.of("iron_ingot", 4)).get("iron_block"));
        assertTrue(steps.stream().anyMatch(s -> s.item().equals("raw_iron") && s.amount() == 5));
    }

    @Test
    public void whatIsInTheBagIsUsedFirst() {
        Map<String, Integer> stock = Map.of("birch_planks", 4);
        List<Step> steps = plan().plan("crafting_table", 1, stock);
        assertEquals(1, steps.size());
        assertEquals(Map.of("birch_planks", 4), steps.get(0).uses());
    }

    @Test
    public void unknownThingsAreRefused() {
        assertFalse(plan().possible("elytra_box"));
        assertNull(plan().plan("elytra_box", 1, Map.of()));
        assertNull(plan().plan("nether_star", 1, Map.of()));
    }

    @Test
    public void coalIsBurntBeforeWood() {
        Map<String, Integer> stock = Map.of("coal", 3, "raw_iron", 20);
        List<Step> steps = plan().plan("iron_ingot", 20, stock);
        assertEquals(List.of(new Step(Kind.SMELT, "iron_ingot", 20, Map.of("raw_iron", 20, "coal", 3))), steps);
        Map<String, Integer> less = Map.of("coal", 2, "raw_iron", 20); // 20 ta uchun 3 ta ko'mir kerak: yetmasa, yog'och
        assertTrue(plan().plan("iron_ingot", 20, less).stream().anyMatch(s -> s.kind() == Kind.GATHER && s.item().endsWith("_log")));
    }

    @Test
    public void theNearestKindOfWoodIsChosen() {
        assertEquals("oak_log", plan().cheapestLog());
        assertEquals("birch_log", new SupplyPlan(List.of(new Recipe("birch_planks", 4, List.of(List.of("birch_log")), false)), Map.of("oak_log", 9.0, "birch_log", 4.5)).cheapestLog());
    }
}
