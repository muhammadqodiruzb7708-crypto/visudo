package dev.visudo.core.route;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PortalRouterTest {
    @Test
    void shortTripIsWalked() {
        var r = PortalRouter.find(false, 0, 0, false, 56, 0, List.of(), 64);
        assertEquals(1, r.steps().size());
        assertEquals(10, r.seconds(), 1e-9);
        assertEquals(0, r.obsidian());
    }

    @Test
    void longTripBuildsTwoPortalsThroughTheNether() {
        var r = PortalRouter.find(false, 0, 0, false, 8000, 0, List.of(), 20);
        assertEquals(20, r.obsidian());
        assertEquals(List.of(PortalRouter.Kind.BUILD, PortalRouter.Kind.WALK, PortalRouter.Kind.BUILD),
            r.steps().stream().map(PortalRouter.Step::kind).toList());
        assertTrue(r.seconds() < 8000 / PortalRouter.WALK_SPEED / 5);
    }

    @Test
    void withoutObsidianOrPortalsOnlyWalking() {
        var r = PortalRouter.find(false, 0, 0, false, 8000, 0, List.of(), 9);
        assertEquals(1, r.steps().size());
        assertEquals(0, r.obsidian());
    }

    @Test
    void knownPortalsAreUsed() {
        var portals = List.of(new Portal(false, 8, 64, 0), new Portal(true, 1, 64, 0),
            new Portal(true, 1000, 64, 0), new Portal(false, 8000, 64, 0));
        var r = PortalRouter.find(false, 0, 0, false, 8010, 0, portals, 0);
        assertEquals(2, r.steps().stream().filter(s -> s.kind() == PortalRouter.Kind.PORTAL).count());
        assertEquals(0, r.obsidian());
        assertTrue(r.seconds() < 220, "seconds=" + r.seconds());
    }

    @Test
    void linkingRadiusFollowsVanilla() {
        // Overworld'dagi (800, 0) -> Nether nishoni (100, 0); 16 blokdan uzoq portal bog'lanmaydi.
        var near = PortalRouter.find(false, 800, 0, true, 100, 0, List.of(new Portal(false, 800, 64, 0), new Portal(true, 110, 64, 0)), 0);
        assertEquals(110, near.steps().get(0).kind() == PortalRouter.Kind.PORTAL ? near.steps().get(0).x() : -1);
        var far = PortalRouter.find(false, 800, 0, true, 100, 0, List.of(new Portal(false, 800, 64, 0), new Portal(true, 130, 64, 0)), 0);
        assertEquals(100, far.steps().get(0).x());
    }

    @Test
    void bookSavesAndMergesNearbyEntries(@TempDir Path dir) throws IOException {
        PortalBook book = new PortalBook();
        assertTrue(book.add(new Portal(false, 10, 64, 10)));
        assertFalse(book.add(new Portal(false, 11, 65, 10)));
        assertTrue(book.add(new Portal(true, 10, 64, 10)));
        Path f = dir.resolve("p.json");
        book.save(f);
        PortalBook other = new PortalBook();
        other.load(f);
        assertEquals(book.all(), other.all());
        Files.writeString(f, "{broken");
        other.load(f);
        assertTrue(other.all().isEmpty());
        assertTrue(Files.exists(dir.resolve("p.json.broken")));
    }
}
