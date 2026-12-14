package dev.visudo.core;

import static org.junit.Assert.*;

import dev.visudo.core.Targeting.Cand;
import dev.visudo.core.Targeting.Order;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class CombatToolsTest {
    private static final List<Cand> MOBS = List.of(
        new Cand(1, 3.0, 20, 10, false),
        new Cand(2, 2.0, 5, 80, false),
        new Cand(3, 6.5, 1, 0, false),
        new Cand(4, 2.5, 12, 30, true),
        new Cand(5, 2.0, 5, 120, false));

    @Test
    public void rangeAndConeFilter() {
        // range 4: ids 1, 2, 4, 5 qualify; the cone of 100 degrees (50 each side) drops 2 (80) and 5 (120)
        assertEquals(List.of(4, 1), Targeting.select(MOBS, 4.0, 100, Order.DISTANCE, false).stream().map(Cand::id).toList());
        assertEquals(List.of(2, 5, 4, 1), Targeting.select(MOBS, 4.0, 360, Order.DISTANCE, false).stream().map(Cand::id).toList());
    }

    @Test
    public void coneExcludesWideAngles() {
        Set<Integer> ids = new HashSet<>();
        for (Cand c : Targeting.select(MOBS, 10, 100, Order.DISTANCE, false)) ids.add(c.id());
        assertEquals(Set.of(1, 3, 4), ids);
        ids.clear();
        for (Cand c : Targeting.select(MOBS, 10, 360, Order.DISTANCE, false)) ids.add(c.id());
        assertEquals(Set.of(1, 2, 3, 4, 5), ids);
    }

    @Test
    public void orders() {
        assertEquals(3, Targeting.select(MOBS, 10, 360, Order.HEALTH, false).get(0).id());
        assertEquals(3, Targeting.select(MOBS, 10, 360, Order.ANGLE, false).get(0).id());
        // equal distance: lower id first, so the choice never flickers between frames
        assertEquals(List.of(2, 5), Targeting.select(MOBS, 2.0, 360, Order.DISTANCE, false).stream().map(Cand::id).toList());
    }

    @Test
    public void playersFirstWhenAsked() {
        assertEquals(4, Targeting.select(MOBS, 10, 360, Order.DISTANCE, true).get(0).id());
        assertNotEquals(4, Targeting.select(MOBS, 10, 360, Order.DISTANCE, false).get(0).id());
    }

    @Test
    public void nothingInRange() {
        assertTrue(Targeting.select(MOBS, 1.0, 360, Order.DISTANCE, false).isEmpty());
        assertTrue(Targeting.select(List.of(), 5, 360, Order.DISTANCE, false).isEmpty());
    }

    @Test
    public void cooldownAndAngles() {
        assertTrue(Targeting.ready(0.95, 0.9));
        assertFalse(Targeting.ready(0.5, 0.9));
        assertEquals(20, Targeting.angleBetween(350, 10), 1e-9);
        assertEquals(180, Targeting.angleBetween(-90, 90), 1e-9);
        assertEquals(0, Targeting.angleBetween(45, 45 + 720), 1e-9);
    }

    @Test
    public void weaponsRankByMaterialThenKind() {
        assertEquals(0, Weapons.score("stick"));
        assertEquals(0, Weapons.score(null));
        assertTrue(Weapons.score("diamond_sword") > Weapons.score("iron_sword"));
        assertTrue(Weapons.score("wooden_sword") > Weapons.score("netherite_axe"));
        assertTrue(Weapons.score("iron_sword") > Weapons.score("iron_axe"));
        assertEquals(2, Weapons.best(List.of("apple", "iron_axe", "diamond_sword", "stone_sword")));
        assertEquals(-1, Weapons.best(List.of("apple", "stick")));
        assertEquals(0, Weapons.best(List.of("iron_sword", "iron_sword")));
    }

    @Test
    public void supportPrefersBelowThenSides() {
        Placement.Solid floorOnly = (x, y, z) -> y < 0;
        assertEquals(0, Placement.support(floorOnly, 5, 0, 5));
        Placement.Solid wallEast = (x, y, z) -> x == 1 && y == 0;
        assertEquals(5, Placement.support(wallEast, 0, 0, 0));
        Placement.Solid ceiling = (x, y, z) -> y == 1;
        assertEquals(1, Placement.support(ceiling, 0, 0, 0));
        assertEquals(-1, Placement.support((x, y, z) -> false, 0, 0, 0));
        // both a side and the floor: the floor wins
        assertEquals(0, Placement.support((x, y, z) -> y < 0 || x == 1, 0, 0, 0));
    }

    @Test
    public void cellsUnderFeetAndAhead() {
        List<int[]> still = Placement.below(10.5, 64.0, 20.5, 0, 0, 2);
        assertEquals(1, still.size());
        assertArrayEquals(new int[] {10, 63, 20}, still.get(0));
        List<int[]> moving = Placement.below(10.9, 64.0, 20.5, 0.2, 0, 2);
        assertEquals(2, moving.size());
        assertArrayEquals(new int[] {11, 63, 20}, moving.get(1));
        List<int[]> jumping = Placement.below(10.5, 65.4, 20.5, 0, 0, 2);
        assertArrayEquals(new int[] {10, 64, 20}, jumping.get(0));
        List<int[]> neg = Placement.below(-0.2, 64.0, -0.2, 0, 0, 2);
        assertArrayEquals(new int[] {-1, 63, -1}, neg.get(0));
    }

    @Test
    public void ringHasFourDistinctNeighbours() {
        Set<String> seen = new HashSet<>();
        for (int[] c : Placement.ring(3, 70, -4)) {
            seen.add(c[0] + "," + c[1] + "," + c[2]);
            assertEquals(70, c[1]);
            assertEquals(1, Math.abs(c[0] - 3) + Math.abs(c[2] + 4));
        }
        assertEquals(4, seen.size());
    }
}
