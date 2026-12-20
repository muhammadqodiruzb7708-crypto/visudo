package dev.visudo.army;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.Test;

public class PlanJsonTest {
    private static final Limits LIM = Limits.defaults(0, 0).withBlocks(id -> id.startsWith("minecraft:") && !id.equals("minecraft:bedrock"));

    private static JobSpec find(Plan p, String id) {
        for (JobSpec s : p.jobs()) if (s.id().equals(id)) return s;
        throw new AssertionError("no spec " + id);
    }

    @Test
    public void findsTheJsonInsideProseAndFences() {
        JsonObject o = JsonText.extractObject("Mana reja:\n```json\n{\"a\": \"}\", \"b\": {\"c\": 1}}\n```\nOmad!");
        assertEquals("}", o.get("a").getAsString());
        assertEquals(1, o.getAsJsonObject("b").get("c").getAsInt());
    }

    @Test
    public void skipsAStrayBraceInProse() {
        JsonObject o = JsonText.extractObject("Men {shunday} deb o'yladim: {\"x\": 2}");
        assertEquals(2, o.get("x").getAsInt());
    }

    @Test
    public void rejectsTextWithoutJson() {
        assertThrows(IllegalArgumentException.class, () -> JsonText.extractObject("hech narsa"));
        assertThrows(IllegalArgumentException.class, () -> JsonText.extractObject(""));
        assertThrows(IllegalArgumentException.class, () -> JsonText.extractObject("{ yarim"));
    }

    @Test
    public void parsesAPlanAndExpandsDefaults() {
        PlanJson.Parsed p = PlanJson.parse("""
            {"title":"Uy","jobs":[
              {"id":"a","kind":"mine","box":[10,64,10,13,66,13],"parts":3},
              {"id":"b","kind":"build","block":"stone","box":[10,64,10,13,64,13],"shape":"floor","dependsOn":["a"]},
              {"id":"c","kind":"attack_move","role":"soldier","at":[20,64,20],"count":2}]}""", LIM);
        assertEquals("Uy", p.plan().title());
        assertEquals(3, p.plan().jobs().size());
        assertEquals(3, find(p.plan(), "a").parts());
        assertEquals(Role.WORKER, find(p.plan(), "a").role());
        assertEquals("minecraft:stone", find(p.plan(), "b").block());
        assertEquals(Shape.FLOOR, find(p.plan(), "b").shape());
        assertEquals(List.of("a"), find(p.plan(), "b").deps());
        assertEquals(2, find(p.plan(), "c").parts());
        assertTrue(p.warnings().isEmpty());
    }

    @Test
    public void dropsBadJobsWithWarningsAndKeepsTheGoodOnes() {
        PlanJson.Parsed p = PlanJson.parse("""
            {"jobs":[
              {"id":"huge","kind":"mine","box":[0,64,0,200,70,5]},
              {"id":"far","kind":"mine","box":[900,64,900,903,66,903]},
              {"id":"low","kind":"mine","box":[0,-200,0,3,-190,3]},
              {"id":"bed","kind":"build","block":"bedrock","box":[0,64,0,1,64,1]},
              {"id":"noblock","kind":"build","box":[0,64,0,1,64,1]},
              {"id":"weird","kind":"teleport","at":[0,64,0]},
              {"id":"nobox","kind":"mine"},
              {"id":"ok","kind":"mine","box":[0,64,0,3,66,3]}]}""", LIM);
        assertEquals(1, p.plan().jobs().size());
        assertEquals("ok", p.plan().jobs().get(0).id());
        assertEquals(7, p.warnings().size());
        assertEquals(7, p.dropped());
    }

    @Test
    public void anEmptyOrBrokenPlanIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> PlanJson.parse("{\"jobs\":[]}", LIM));
        assertThrows(IllegalArgumentException.class, () -> PlanJson.parse("{\"x\":1}", LIM));
        assertThrows(IllegalArgumentException.class, () -> PlanJson.parse("{\"jobs\":[{\"kind\":\"nope\"}]}", LIM));
    }

    @Test
    public void unknownDependenciesAndDuplicateIdsAreRepaired() {
        PlanJson.Parsed p = PlanJson.parse("""
            {"jobs":[
              {"id":"a","kind":"mine","box":[0,64,0,1,64,1],"dependsOn":["zzz","a"]},
              {"id":"a","kind":"mine","box":[3,64,3,4,64,4],"dependsOn":["a"]}]}""", LIM);
        assertEquals("a", p.plan().jobs().get(0).id());
        assertEquals("a_2", p.plan().jobs().get(1).id());
        assertTrue(p.plan().jobs().get(0).deps().isEmpty());
        assertEquals(List.of("a"), p.plan().jobs().get(1).deps());
    }

    @Test
    public void cycleIsCutAtOneEdgeNotEverywhere() {
        PlanJson.Parsed p = PlanJson.parse("""
            {"jobs":[
              {"id":"a","kind":"mine","box":[0,64,0,1,64,1]},
              {"id":"b","kind":"mine","box":[0,64,0,1,64,1],"dependsOn":["a","c"]},
              {"id":"c","kind":"mine","box":[0,64,0,1,64,1],"dependsOn":["b"]}]}""", LIM);
        // b -> a stays (not part of the loop); the b <-> c loop is cut once
        assertTrue(find(p.plan(), "b").deps().contains("a"));
        int edges = find(p.plan(), "b").deps().contains("c") ? 1 : 0;
        edges += find(p.plan(), "c").deps().contains("b") ? 1 : 0;
        assertEquals(1, edges);
        assertFalse(p.warnings().isEmpty());
    }

    @Test
    public void tooManyJobsAreTruncated() {
        StringBuilder sb = new StringBuilder("{\"jobs\":[");
        for (int i = 0; i < 50; i++) sb.append(i > 0 ? "," : "").append("{\"id\":\"j").append(i).append("\",\"kind\":\"mine\",\"box\":[0,64,0,1,64,1]}");
        sb.append("]}");
        PlanJson.Parsed p = PlanJson.parse(sb.toString(), LIM);
        assertEquals(LIM.maxJobs(), p.plan().jobs().size());
    }

    @Test
    public void partsAreCappedAndMoveJobsNeedAPoint() {
        PlanJson.Parsed p = PlanJson.parse("""
            {"jobs":[
              {"id":"a","kind":"mine","box":[0,64,0,9,64,9],"parts":99},
              {"id":"m","kind":"move","at":[1,2]}]}""", LIM);
        assertEquals(1, p.plan().jobs().size());
        assertEquals(LIM.maxParts(), p.plan().jobs().get(0).parts());
    }

    @Test
    public void presetsBuildPlansThatPassTheChecks() {
        Plan house = Missions.house(new Box(0, 64, 0, 6, 68, 6), "oak_planks", "stone", "oak_planks", 2);
        PlanJson.Parsed p = PlanJson.check(house.title(), house.jobs(), LIM);
        assertEquals(4, p.plan().jobs().size());
        assertEquals(List.of("walls"), find(p.plan(), "roof").deps());
        assertEquals("minecraft:stone", find(p.plan(), "floor").block());
        assertThrows(IllegalArgumentException.class, () -> Missions.house(new Box(0, 0, 0, 1, 1, 1), "a", "b", "c", 1));
        assertThrows(IllegalArgumentException.class, () -> Missions.assault(0, 0, 0, 0, 0));
    }

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    @Test
    public void survivalCommandsParse() {
        Cmd.Spawn s = (Cmd.Spawn) Cmd.parse(json("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":3,\"survive\":true,\"goal\":\"iron\"}"), LIM);
        assertTrue(s.survive());
        assertEquals(Survival.Goal.IRON, s.goal());
        assertEquals(3, s.count());
        Cmd.Spawn plain = (Cmd.Spawn) Cmd.parse(json("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":2}"), LIM);
        assertFalse(plain.survive());

        Cmd.Give g = (Cmd.Give) Cmd.parse(json("{\"type\":\"order\",\"kind\":\"survive\",\"units\":[\"3\"],\"goal\":\"wood\"}"), LIM);
        assertEquals(OrderKind.SURVIVE, g.kind());
        assertEquals("wood", g.target());
        assertFalse(g.hasPoint());
        Cmd.Give auto = (Cmd.Give) Cmd.parse(json("{\"type\":\"order\",\"kind\":\"survive\",\"units\":\"all\"}"), LIM);
        assertEquals("auto", auto.target());
    }

    @Test
    public void commandsParseFromJson() {
        Cmd c = Cmd.parse(json("{\"type\":\"spawn\",\"role\":\"archer\",\"count\":99}"), LIM);
        assertEquals(new Cmd.Spawn(Role.ARCHER, 16), c);

        Cmd.Give g = (Cmd.Give) Cmd.parse(json("{\"type\":\"order\",\"kind\":\"attack_move\",\"units\":[\"u1\",\"u2\"],\"at\":[10,20]}"), LIM);
        assertEquals(OrderKind.ATTACK_MOVE, g.kind());
        assertEquals(List.of("u1", "u2"), g.sel().ids());
        assertEquals(10, g.x(), 0);
        assertEquals(20, g.z(), 0);
        assertFalse(g.hasY());

        Cmd.Give g3 = (Cmd.Give) Cmd.parse(json("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[1,70,2]}"), LIM);
        assertTrue(g3.hasY());
        assertEquals(70, g3.y(), 0);
        assertEquals("all", g3.sel().scope());

        Cmd.Give stop = (Cmd.Give) Cmd.parse(json("{\"type\":\"order\",\"kind\":\"stop\"}"), LIM);
        assertEquals(OrderKind.IDLE, stop.kind());
        assertEquals("selected", stop.sel().scope());

        Cmd.Give patrol = (Cmd.Give) Cmd.parse(json("{\"type\":\"order\",\"kind\":\"patrol\",\"units\":\"role:soldier\",\"points\":[[0,0],[5,5],[9,9]]}"), LIM);
        assertEquals(3, patrol.points().size());
        assertEquals(Role.SOLDIER, patrol.sel().role());
    }

    @Test
    public void badCommandsAreRefusedWithAMessage() {
        String[] bad = {
            "{}", "{\"type\":\"dance\"}", "{\"type\":\"spawn\",\"role\":\"king\"}",
            "{\"type\":\"order\",\"kind\":\"move\"}", "{\"type\":\"order\",\"kind\":\"move\",\"at\":[9999,9999]}",
            "{\"type\":\"order\",\"kind\":\"attack\"}", "{\"type\":\"order\",\"kind\":\"patrol\",\"points\":[[0,0]]}",
            "{\"type\":\"order\",\"kind\":\"mine\",\"at\":[0,0]}", "{\"type\":\"order\",\"kind\":\"stop\",\"units\":\"everyone\"}",
            "{\"type\":\"ai\",\"prompt\":\"\"}", "{\"type\":\"select\",\"mode\":\"explode\"}",
            "{\"type\":\"mission\"}", "{\"type\":\"mission\",\"preset\":\"clear\"}",
        };
        for (String s : bad) {
            IllegalArgumentException e = assertThrows(s, IllegalArgumentException.class, () -> Cmd.parse(json(s), LIM));
            assertFalse(s, e.getMessage() == null || e.getMessage().isBlank());
        }
    }

    @Test
    public void missionPresetsAndCustomPlansBecomeMissionCommands() {
        Cmd.Mission m = (Cmd.Mission) Cmd.parse(json("{\"type\":\"mission\",\"preset\":\"build\",\"box\":[0,64,0,4,64,4],\"block\":\"stone\",\"workers\":2}"), LIM);
        assertEquals(2, m.plan().jobs().size());
        assertEquals("minecraft:stone", find(m.plan(), "build").block());
        Cmd.Mission h = (Cmd.Mission) Cmd.parse(json("{\"type\":\"mission\",\"preset\":\"house\",\"box\":[0,64,0,6,68,6]}"), LIM);
        assertEquals(4, h.plan().jobs().size());
        Cmd.Mission a = (Cmd.Mission) Cmd.parse(json("{\"type\":\"mission\",\"preset\":\"assault\",\"at\":[30,64,30],\"soldiers\":2,\"archers\":1}"), LIM);
        assertEquals(2, a.plan().jobs().size());
        Cmd.Mission custom = (Cmd.Mission) Cmd.parse(json("{\"type\":\"mission\",\"maxUnits\":2,\"plan\":{\"jobs\":[{\"kind\":\"mine\",\"box\":[0,64,0,2,64,2]}]}}"), LIM);
        assertEquals(2, custom.maxUnits());
        assertEquals("j1", custom.plan().jobs().get(0).id());
        assertThrows(IllegalArgumentException.class, () -> Cmd.parse(json("{\"type\":\"mission\",\"preset\":\"build\",\"box\":[0,64,0,4,64,4],\"block\":\"bedrock\"}"), LIM));
        // a custom plan that loses a job on the way is refused whole
        assertThrows(IllegalArgumentException.class, () -> Cmd.parse(json("{\"type\":\"mission\",\"plan\":{\"jobs\":[{\"kind\":\"mine\",\"box\":[0,64,0,2,64,2]},{\"kind\":\"build\",\"block\":\"bedrock\",\"box\":[0,64,0,2,64,2]}]}}"), LIM));
        assertEquals(new Cmd.Confirm(true), Cmd.parse(json("{\"type\":\"confirm\"}"), LIM));
        assertEquals(new Cmd.Confirm(false), Cmd.parse(json("{\"type\":\"reject\"}"), LIM));
    }
}
