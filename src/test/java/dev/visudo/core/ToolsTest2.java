package dev.visudo.core;

import static org.junit.Assert.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/** Armor ranking, inventory tidying, macros and the tick timer. */
public class ToolsTest2 {
    // ---- armor

    @Test
    public void armorSlotsAndTiers() {
        assertEquals(Armor.HEAD, Armor.slot("iron_helmet"));
        assertEquals(Armor.HEAD, Armor.slot("turtle_helmet"));
        assertEquals(Armor.CHEST, Armor.slot("netherite_chestplate"));
        assertEquals(Armor.LEGS, Armor.slot("leather_leggings"));
        assertEquals(Armor.FEET, Armor.slot("golden_boots"));
        assertEquals(-1, Armor.slot("elytra"));
        assertEquals(-1, Armor.slot("iron_sword"));
        assertEquals(-1, Armor.slot(null));
        assertTrue(Armor.tier("netherite_helmet") > Armor.tier("diamond_helmet"));
        assertTrue(Armor.tier("diamond_helmet") > Armor.tier("iron_helmet"));
        assertTrue(Armor.tier("iron_helmet") > Armor.tier("chainmail_helmet"));
        assertTrue(Armor.tier("chainmail_helmet") > Armor.tier("golden_helmet"));
        assertTrue(Armor.tier("golden_helmet") > Armor.tier("leather_helmet"));
        assertTrue(Armor.tier("leather_helmet") > Armor.tier("unknown_helmet"));
    }

    @Test
    public void armorMaterialBeatsDurabilityAndSimilarPiecesAreNotSwapped() {
        int newLeather = Armor.score("leather_helmet", 1.0), wornDiamond = Armor.score("diamond_helmet", 0.1);
        assertFalse(Armor.better(newLeather, wornDiamond));
        assertTrue(Armor.better(Armor.score("iron_chestplate", 1.0), Armor.score("leather_chestplate", 1.0)));
        assertFalse("same piece, almost same wear", Armor.better(Armor.score("iron_boots", 0.9), Armor.score("iron_boots", 0.85)));
        assertTrue("same material, far fresher", Armor.better(Armor.score("iron_boots", 1.0), Armor.score("iron_boots", 0.2)));
        assertFalse(Armor.usable(0.02));
        assertTrue(Armor.usable(0.5));
    }

    // ---- inventory plan, checked by acting out the clicks the way the game treats a left click

    private static final class Sim {
        final String[] keys;
        final int[] counts;
        final java.util.Map<String, Integer> maxOf = new java.util.HashMap<>();
        String cursorKey;
        int cursorCount;

        Sim(String[] k, int[] c, int[] m) {
            keys = k.clone();
            counts = c.clone();
            for (int i = 0; i < k.length; i++) if (k[i] != null) maxOf.put(k[i], m[i]);
        }

        int[] max() {
            int[] r = new int[keys.length];
            for (int i = 0; i < r.length; i++) r[i] = keys[i] == null ? 0 : maxOf.get(keys[i]);
            return r;
        }

        void click(int slot) {
            if (cursorKey == null) {
                cursorKey = keys[slot];
                cursorCount = counts[slot];
                keys[slot] = null;
                counts[slot] = 0;
            } else if (keys[slot] == null) {
                keys[slot] = cursorKey;
                counts[slot] = cursorCount;
                cursorKey = null;
                cursorCount = 0;
            } else if (keys[slot].equals(cursorKey)) {
                int t = Math.min(maxOf.get(keys[slot]) - counts[slot], cursorCount);
                counts[slot] += t;
                cursorCount -= t;
                if (cursorCount == 0) cursorKey = null;
            } else {
                String k = keys[slot];
                int c = counts[slot];
                keys[slot] = cursorKey;
                counts[slot] = cursorCount;
                cursorKey = k;
                cursorCount = c;
            }
        }

        void run(InventoryPlan.Op op) {
            click(op.from());
            click(op.to());
            click(op.from());
            assertNull("the cursor is empty after a step", cursorKey);
        }
    }

    private static int total(String[] k, int[] c, String key) {
        int t = 0;
        for (int i = 0; i < k.length; i++) if (key.equals(k[i])) t += c[i];
        return t;
    }

    private static void assertTidy(Sim s) {
        boolean seenEmpty = false;
        for (int i = 0; i < s.keys.length; i++) {
            if (s.keys[i] == null) {
                seenEmpty = true;
                continue;
            }
            assertFalse("no gaps before items", seenEmpty);
            if (i > 0 && s.keys[i - 1] != null) assertTrue("keys are in order", s.keys[i - 1].compareTo(s.keys[i]) <= 0);
        }
        for (int i = 0; i < s.keys.length; i++) {
            for (int j = i + 1; j < s.keys.length; j++) {
                if (s.keys[i] != null && s.keys[i].equals(s.keys[j])) assertTrue("at most one unfinished stack per item", s.counts[i] == s.maxOf.get(s.keys[i]) || s.counts[j] == s.maxOf.get(s.keys[i]));
            }
        }
    }

    @Test
    public void planMergesAndSortsASmallInventory() {
        String[] keys = {null, "stone|0", "apple|0", null, "stone|0", "apple|0"};
        int[] counts = {0, 10, 3, 0, 20, 4};
        int[] max = {0, 64, 64, 0, 64, 64};
        Sim s = new Sim(keys, counts, max);
        for (InventoryPlan.Op op : InventoryPlan.plan(keys, counts, max)) s.run(op);
        assertEquals("apple|0", s.keys[0]);
        assertEquals(7, s.counts[0]);
        assertEquals("stone|0", s.keys[1]);
        assertEquals(30, s.counts[1]);
        for (int i = 2; i < 6; i++) assertNull(s.keys[i]);
    }

    @Test
    public void planKeepsRemaindersWhenAStackIsFull() {
        String[] keys = {"dirt|0", "dirt|0", "dirt|0"};
        int[] counts = {60, 60, 60};
        int[] max = {64, 64, 64};
        Sim s = new Sim(keys, counts, max);
        for (InventoryPlan.Op op : InventoryPlan.plan(keys, counts, max)) s.run(op);
        assertEquals(180, total(s.keys, s.counts, "dirt|0"));
        assertEquals(64, s.counts[0]);
        assertEquals(64, s.counts[1]);
        assertEquals(52, s.counts[2]);
    }

    @Test
    public void planIsEmptyForATidyInventory() {
        String[] keys = {"apple|0", "stone|0", null};
        int[] counts = {3, 30, 0};
        assertTrue(InventoryPlan.plan(keys, counts, new int[] {64, 64, 0}).isEmpty());
        assertTrue(InventoryPlan.plan(new String[] {null, null}, new int[2], new int[2]).isEmpty());
    }

    @Test
    public void planWorksOnRandomInventories() {
        String[] items = {"apple|0", "bread|0", "cobble|0", "dirt|0", "sword|0", "sword|1", "pearl|0"};
        int[] stack = {64, 64, 64, 64, 1, 1, 16};
        Random rnd = new Random(42);
        for (int round = 0; round < 300; round++) {
            int n = 27;
            String[] keys = new String[n];
            int[] counts = new int[n];
            int[] max = new int[n];
            for (int i = 0; i < n; i++) {
                if (rnd.nextInt(3) == 0) continue;
                int it = rnd.nextInt(items.length);
                keys[i] = items[it];
                max[i] = stack[it];
                counts[i] = 1 + rnd.nextInt(stack[it]);
            }
            Sim s = new Sim(keys, counts, max);
            int[] before = new int[items.length];
            for (int it = 0; it < items.length; it++) before[it] = total(keys, counts, items[it]);
            List<InventoryPlan.Op> ops = InventoryPlan.plan(keys, counts, max);
            assertTrue("a plan is never longer than the work needed", ops.size() <= 2 * n);
            for (InventoryPlan.Op op : ops) s.run(op);
            for (int it = 0; it < items.length; it++) assertEquals("nothing is lost: " + items[it], before[it], total(s.keys, s.counts, items[it]));
            assertTidy(s);
            assertTrue("a second plan has nothing left to do", InventoryPlan.plan(s.keys, s.counts, s.max()).isEmpty());
        }
    }

    // ---- macros

    @Test
    public void macroNamesAndTexts() {
        assertTrue(Macros.validName("home"));
        assertFalse(Macros.validName("a b"));
        assertFalse(Macros.validName(""));
        assertTrue(Macros.validText("/home base"));
        assertTrue(Macros.validText("  salom  "));
        assertFalse(Macros.validText("   "));
        assertFalse(Macros.validText("two\nlines"));
        assertFalse(Macros.validText("x".repeat(257)));
        assertTrue(Macros.validText("x".repeat(256)));
        assertFalse(Macros.validText(null));
    }

    @Test
    public void macroAddReplaceRemoveAndLimit() {
        Macros m = new Macros();
        assertTrue(m.add("home", 71, "/home"));
        assertTrue(m.add("HOME", -5, "  /sethome  "));
        assertEquals(1, m.size());
        assertEquals(-1, m.get("home").key());
        assertEquals("/sethome", m.get("home").text());
        assertFalse(m.add("bad name", 1, "x"));
        assertFalse(m.add("x", 1, ""));
        assertTrue(m.remove("Home"));
        assertFalse(m.remove("home"));
        for (int i = 0; i < Macros.MAX; i++) assertTrue(m.add("m" + i, -1, "t"));
        assertFalse(m.add("extra", -1, "t"));
        assertTrue(m.add("m3", 5, "changed"));
    }

    @Test
    public void macroFileRoundTripAndBrokenFile() throws Exception {
        Path dir = Files.createTempDirectory("visudo-mac");
        Path f = dir.resolve("macros.json");
        Macros a = new Macros();
        a.add("home", 71, "/home");
        a.add("gg", -1, "good game");
        a.save(f);
        Macros b = new Macros();
        assertTrue(b.load(f));
        assertEquals(2, b.size());
        assertEquals(71, b.get("home").key());
        assertEquals("good game", b.get("gg").text());
        Files.writeString(f, "[[[");
        assertFalse(new Macros().load(f));
        assertTrue(Files.exists(dir.resolve("macros.json.broken")));
    }

    @Test
    public void macroFileSkipsBadEntries() throws Exception {
        Path f = Files.createTempFile("visudo-mac", ".json");
        Files.writeString(f, "{\"macros\":[{\"name\":\"ok\",\"key\":-1,\"text\":\"hi\"},{\"name\":\"bad name\",\"key\":1,\"text\":\"x\"},{\"name\":\"nokey\"}]}");
        Macros m = new Macros();
        assertTrue(m.load(f));
        assertEquals(1, m.size());
    }

    // ---- the tick timer

    static final class Slow extends Module {
        final long ns;

        Slow(String name, long ns) {
            super(name, "slow", Category.MISC);
            this.ns = ns;
        }

        @Override
        protected void onTick() {
            long end = System.nanoTime() + ns;
            while (System.nanoTime() < end) {
                // wait
            }
        }
    }

    @Test
    public void tickTimeIsMeasuredPerModuleAndResetWhenOff() {
        Modules.clear();
        Slow slow = new Slow("slow-one", 2_000_000), quick = new Slow("quick-one", 0);
        Modules.register(slow);
        Modules.register(quick);
        assertEquals(0, slow.avgTickMillis(), 0);
        Modules.setEnabled(slow, true);
        Modules.setEnabled(quick, true);
        for (int i = 0; i < 5; i++) Modules.tick();
        assertTrue("slow module is at least ~2 ms, got " + slow.avgTickMillis(), slow.avgTickMillis() >= 1.9);
        assertTrue(quick.avgTickMillis() < slow.avgTickMillis());
        Modules.setEnabled(slow, false);
        assertEquals(0, slow.avgTickMillis(), 0);
        Modules.clear();
    }

    // ---- key names typed by the user

    @Test
    public void keyNamesCanBeTyped() {
        assertEquals(71, dev.visudo.menu.KeyNames.code("g"));
        assertEquals(295, dev.visudo.menu.KeyNames.code("F6"));
        assertEquals(321, dev.visudo.menu.KeyNames.code("num 1"));
        assertEquals(321, dev.visudo.menu.KeyNames.code("NUM1"));
        assertEquals(32, dev.visudo.menu.KeyNames.code("Space"));
        assertEquals(-1, dev.visudo.menu.KeyNames.code("none"));
        assertEquals(-1, dev.visudo.menu.KeyNames.code("Yo'q"));
        assertEquals(-2, dev.visudo.menu.KeyNames.code("blah"));
        assertEquals(-2, dev.visudo.menu.KeyNames.code(""));
        assertEquals(-2, dev.visudo.menu.KeyNames.code(null));
        for (int k : new int[] {65, 90, 48, 290, 314, 257, 262, 340}) assertEquals(k, dev.visudo.menu.KeyNames.code(dev.visudo.menu.KeyNames.name(k)));
    }
}
