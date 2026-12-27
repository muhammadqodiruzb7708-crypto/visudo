package dev.visudo.army;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class BlueprintTest {
    /** 5x10x5 bo'sh minora; 5-8-qatlamlar bo'sh. */
    private static Blueprint tower() {
        Box b = new Box(100, 60, -20, 104, 69, -16);
        List<Blueprint.Cell> cells = new ArrayList<>();
        for (int y = 60; y <= 69; y++) {
            if (y >= 64 && y <= 67) continue;
            for (int x = 100; x <= 104; x++) for (int z = -20; z <= -16; z++) {
                if (Shape.WALLS.contains(b, x, y, z)) cells.add(new Blueprint.Cell(x, y, z, "minecraft:stone"));
            }
        }
        return new Blueprint("minora", b, cells);
    }

    @Test
    public void looksUpCellsByPosition() {
        Blueprint p = tower();
        assertEquals("minecraft:stone", p.at(100, 60, -20));
        assertNull(p.at(102, 60, -18)); // ichi bo'sh
        assertNull(p.at(100, 64, -20));
        assertNull(p.at(105, 60, -20)); // qo'shni katak boshqa qatorning kaliti bilan adashmasin
        assertNull(p.at(99, 60, -19));
    }

    @Test
    public void partsCoverEveryCellOnce() {
        Blueprint p = tower();
        Set<Blueprint.Cell> seen = new HashSet<>();
        int n = 0;
        for (JobSpec s : Missions.schematic(p, 3, false).jobs()) {
            for (Box part : s.box().split(s.parts())) {
                n += p.in(part).size();
                seen.addAll(p.in(part));
            }
        }
        assertEquals(p.cells().size(), n);
        assertEquals(new HashSet<>(p.cells()), seen);
    }

    @Test
    public void layersFollowEachOtherAndEmptyOnesAreLeftOut() {
        List<JobSpec> jobs = Missions.schematic(tower(), 2, true).jobs();
        assertEquals(List.of("clear", "layer1", "layer2"), jobs.stream().map(JobSpec::id).toList());
        assertEquals(List.of("clear"), jobs.get(1).deps());
        assertEquals(List.of("layer1"), jobs.get(2).deps());
        assertEquals(68, jobs.get(2).box().y1());
        assertEquals(69, jobs.get(2).box().y2());
    }

    @Test
    public void planCheckKeepsTheBlueprintAndTheLimits() {
        Blueprint p = tower();
        PlanJson.Parsed ok = PlanJson.check("x", Missions.schematic(p, 2, true).jobs(), Limits.defaults(100, -20));
        assertEquals(0, ok.dropped());
        for (JobSpec s : ok.plan().jobs()) assertSame(p, s.blueprint());
        boolean refused = false;
        try {
            refused = PlanJson.check("x", Missions.schematic(p, 2, true).jobs(), Limits.defaults(5000, 0)).dropped() > 0;
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        assertTrue(refused);
    }

    @Test
    public void baseGoesBeforeTheFirstLayerAndIsNotDugOut() {
        Blueprint p = tower();
        int y = p.box.y1();
        Blueprint.Cell first = p.cells().get(0);
        Blueprint grown = p.onBase(List.of(new Blueprint.Cell(first.x(), y - 2, first.z(), "minecraft:dirt"), new Blueprint.Cell(first.x(), y - 1, first.z(), "minecraft:dirt")));
        assertEquals(y - 2, grown.box.y1());
        assertEquals(p.cells().size() + 2, grown.cells().size());
        assertEquals("minecraft:dirt", grown.at(first.x(), y - 1, first.z()));
        List<JobSpec> jobs = Missions.onBase(Missions.schematic(p, 2, true), p, grown).jobs();
        assertEquals("clear", jobs.get(0).id());
        assertEquals(y, jobs.get(0).box().y1());
        assertEquals("base", jobs.get(1).id());
        assertEquals(List.of("clear"), jobs.get(1).deps());
        assertEquals(y - 1, jobs.get(1).box().y2());
        assertEquals("layer1", jobs.get(2).id());
        assertEquals(List.of("base"), jobs.get(2).deps());
        assertSame(grown, jobs.get(2).blueprint());
        Plan same = Missions.schematic(p, 2, true);
        assertSame(same, Missions.onBase(same, p, p));
    }

    @Test
    public void ordinaryJobsHaveNoBlueprint() {
        assertFalse(Missions.house(new Box(0, 0, 0, 4, 4, 4), "a", "b", "c", 2).jobs().stream().anyMatch(s -> s.blueprint() != null));
    }

    @Test
    public void quarterTurnsKeepTheCornerAndComeBackAfterFour() {
        int w = 5, l = 3;
        for (int x = 0; x < w; x++) for (int z = 0; z < l; z++) {
            int[] p = {x, z};
            int pw = w, pl = l;
            for (int i = 1; i <= 4; i++) {
                p = Blueprint.turn(p[0], p[1], pw, pl, 1);
                int t = pw;
                pw = pl;
                pl = t;
                assertTrue(p[0] >= 0 && p[0] < pw && p[1] >= 0 && p[1] < pl);
                assertEquals(List.of(p[0], p[1]), List.of(Blueprint.turn(x, z, w, l, i)[0], Blueprint.turn(x, z, w, l, i)[1]));
            }
        }
        // shimoliy-g'arbiy burchak soat mili bo'yicha burilganda shimoliy-sharqqa o'tadi
        assertEquals(2, Blueprint.turn(0, 0, w, l, 1)[0]);
        assertEquals(0, Blueprint.turn(0, 0, w, l, 1)[1]);
    }

    @Test
    public void waterIsPouredLast() {
        Box b = new Box(0, 0, 0, 2, 1, 0);
        Blueprint p = new Blueprint("hovuz", b, List.of(new Blueprint.Cell(0, 0, 0, "minecraft:stone"),
            new Blueprint.Cell(1, 0, 0, "minecraft:water[level=0]"), new Blueprint.Cell(2, 0, 0, "minecraft:oak_slab[type=bottom,waterlogged=true]")));
        List<JobSpec> jobs = Missions.schematic(p, 1, false).jobs();
        JobSpec last = jobs.get(jobs.size() - 1);
        assertTrue(last.wet());
        assertEquals(List.of("layer1"), last.deps());
        assertFalse(jobs.get(0).wet());
    }
}
