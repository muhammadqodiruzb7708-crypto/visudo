package dev.visudo.core;

import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class CoreTest {
    static final class Fake implements Safe.Host {
        long now = 1000;
        final List<String> said = new ArrayList<>(), logged = new ArrayList<>();

        public void say(String text) { said.add(text); }
        public void log(String text, Throwable t) { logged.add(text); }
        public long now() { return now; }
    }

    static class Probe extends Module {
        final IntSetting power = add(new IntSetting("power", "p", 3, 1, 10));
        final BoolSetting loud = add(new BoolSetting("loud", "l", false));
        final DoubleSetting gain = add(new DoubleSetting("gain", "g", 1.5, 0.0, 4.0));
        int enables, disables, ticks;
        boolean failEnable, failDisable, failTick;

        Probe(String name) { super(name, "test module", Category.MISC); }

        @Override protected void onEnable() { enables++; if (failEnable) throw new IllegalStateException("enable"); }
        @Override protected void onDisable() { disables++; if (failDisable) throw new IllegalStateException("disable"); }
        @Override protected void onTick() { ticks++; if (failTick) throw new IllegalStateException("tick"); }
    }

    static class NeverSaved extends Probe {
        NeverSaved() { super("never"); }
        @Override public boolean persistEnabled() { return false; }
    }

    Fake host;

    @Before public void setUp() {
        Modules.clear();
        host = new Fake();
        Safe.install(host);
    }

    @After public void tearDown() { Modules.clear(); Safe.install(null); }

    // ---- settings
    @Test public void intSettingParsesWithinRangeOnly() {
        IntSetting s = new IntSetting("n", "", 3, 1, 10);
        assertTrue(s.parse("7")); assertEquals(7, (int) s.get());
        assertFalse(s.parse("11")); assertFalse(s.parse("0")); assertFalse(s.parse("abc")); assertFalse(s.parse(null));
        assertEquals(7, (int) s.get());
        assertEquals("7 (1..10)", s.describe());
    }

    @Test public void doubleSettingRejectsNaNAndOutOfRange() {
        DoubleSetting s = new DoubleSetting("d", "", 1.0, 0.0, 2.0);
        assertTrue(s.parse("0.5")); assertFalse(s.parse("NaN")); assertFalse(s.parse("2.5"));
        assertEquals(0.5, s.get(), 0);
    }

    @Test public void boolSettingParsesWords() {
        BoolSetting s = new BoolSetting("b", "", false);
        assertTrue(s.parse("on")); assertTrue(s.get());
        assertTrue(s.parse("OFF")); assertFalse(s.get());
        assertFalse(s.parse("maybe"));
    }

    @Test public void settingJsonRejectsWrongTypes() {
        IntSetting s = new IntSetting("n", "", 3, 1, 10);
        assertFalse(s.fromJson(new com.google.gson.JsonPrimitive("5")));
        assertFalse(s.fromJson(new com.google.gson.JsonPrimitive(2.5)));
        assertFalse(s.fromJson(new com.google.gson.JsonPrimitive(99)));
        assertTrue(s.fromJson(new com.google.gson.JsonPrimitive(4)));
        assertEquals(4, (int) s.get());
        s.reset(); assertEquals(3, (int) s.get());
    }

    @Test(expected = IllegalArgumentException.class) public void badRangeIsRejected() { new IntSetting("n", "", 20, 1, 10); }

    @Test(expected = IllegalArgumentException.class) public void duplicateSettingIsRejected() {
        new Module("x", "", Category.MISC) {
            { add(new BoolSetting("a", "", true)); add(new BoolSetting("a", "", true)); }
        };
    }

    // ---- modules
    @Test public void toggleRunsHooksOnce() {
        Probe m = new Probe("a"); Modules.register(m);
        assertTrue(Modules.toggle(m)); assertTrue(m.isEnabled()); assertEquals(1, m.enables);
        assertTrue(Modules.setEnabled(m, true)); assertEquals("no second onEnable", 1, m.enables);
        Modules.tick(); Modules.tick(); assertEquals(2, m.ticks);
        assertTrue(Modules.toggle(m)); assertFalse(m.isEnabled()); assertEquals(1, m.disables);
        Modules.tick(); assertEquals("no tick while off", 2, m.ticks);
    }

    @Test public void failingOnEnableLeavesModuleOff() {
        Probe m = new Probe("a"); m.failEnable = true; Modules.register(m);
        assertFalse(Modules.setEnabled(m, true));
        assertFalse(m.isEnabled());
        assertEquals("cleanup ran", 1, m.disables);
        assertFalse(host.logged.isEmpty());
    }

    @Test public void failingOnDisableStillTurnsOff() {
        Probe m = new Probe("a"); Modules.register(m);
        Modules.setEnabled(m, true); m.failDisable = true;
        Modules.setEnabled(m, false);
        assertFalse(m.isEnabled());
    }

    @Test public void moduleThatKeepsFailingIsSwitchedOff() {
        Probe bad = new Probe("bad"), good = new Probe("good");
        Modules.register(bad); Modules.register(good);
        Modules.setEnabled(bad, true); Modules.setEnabled(good, true);
        bad.failTick = true;
        for (int i = 0; i < 3; i++) { host.now += 100; Modules.tick(); }
        assertFalse("bad is off after 3 failures", bad.isEnabled());
        assertTrue("good keeps running", good.isEnabled());
        assertEquals(3, good.ticks);
        assertEquals(1, host.said.size());
        assertTrue(host.said.get(0).contains("bad"));
        Modules.tick(); assertEquals("bad no longer ticks", 3, bad.ticks);
    }

    @Test public void slowFailuresDoNotAddUp() {
        Probe m = new Probe("slow"); Modules.register(m); Modules.setEnabled(m, true);
        m.failTick = true;
        for (int i = 0; i < 6; i++) { host.now += 3000; Modules.tick(); }
        assertTrue("one failure every 3 s stays on", m.isEnabled());
        assertTrue(host.said.isEmpty());
    }

    @Test public void duplicateModuleNameIsRejected() {
        Modules.register(new Probe("a"));
        try { Modules.register(new Probe("A")); fail(); } catch (IllegalArgumentException expected) { }
    }

    @Test public void onChangeFiresOnToggle() {
        Probe m = new Probe("a"); Modules.register(m);
        int[] n = {0}; Modules.onChange(() -> n[0]++);
        Modules.toggle(m); Modules.toggle(m);
        assertEquals(2, n[0]);
    }

    // ---- config
    @Test public void configRoundTrip() throws Exception {
        Probe a = new Probe("a"); NeverSaved n = new NeverSaved();
        Modules.register(a); Modules.register(n);
        a.power.set(8); a.loud.set(true); a.gain.set(2.25);
        Modules.setEnabled(a, true); Modules.setEnabled(n, true);
        Path f = Files.createTempFile("visudo", ".json");
        Config.save(f);
        assertFalse("no temp file left", Files.exists(f.resolveSibling(f.getFileName() + ".tmp")));

        Modules.clear();
        Probe a2 = new Probe("a"); NeverSaved n2 = new NeverSaved();
        Modules.register(a2); Modules.register(n2);
        assertTrue(Config.load(f));
        assertEquals(8, (int) a2.power.get()); assertTrue(a2.loud.get()); assertEquals(2.25, a2.gain.get(), 0);
        assertTrue(a2.isEnabled());
        assertFalse("module that opts out is never started by the config", n2.isEnabled());
        assertFalse(Config.toJson().getAsJsonObject("modules").getAsJsonObject("never").has("enabled"));
    }

    @Test public void configSkipsUnknownAndInvalid() {
        Probe a = new Probe("a"); Modules.register(a);
        JsonObject root = JsonParser.parseString("{\"modules\":{\"a\":{\"enabled\":true,\"settings\":{\"power\":99,\"gain\":3.0,\"nope\":1}},\"ghost\":{}}}").getAsJsonObject();
        int skipped = Config.apply(root);
        assertEquals(3, skipped);
        assertEquals("invalid value ignored", 3, (int) a.power.get());
        assertEquals(3.0, a.gain.get(), 0);
        assertTrue(a.isEnabled());
    }

    @Test public void brokenConfigIsSetAside() throws Exception {
        Probe a = new Probe("a"); Modules.register(a);
        Path f = Files.createTempFile("visudo", ".json");
        Files.writeString(f, "{ this is not json");
        assertFalse(Config.load(f));
        assertFalse(Files.exists(f));
        assertTrue(Files.exists(f.resolveSibling(f.getFileName() + ".broken")));
        assertFalse(Config.load(f.resolveSibling("missing.json")));
    }

    // ---- keys
    @Test public void keyIsSavedRestoredAndClearable() throws Exception {
        Probe a = new Probe("a"); Modules.register(a);
        assertEquals(-1, a.key());
        int[] saves = {0};
        Modules.onChange(() -> saves[0]++);
        Modules.setKey(a, 71);
        assertEquals(71, a.key());
        assertEquals("a change is saved once", 1, saves[0]);
        Modules.setKey(a, 71);
        assertEquals("same key again is not a change", 1, saves[0]);
        Path f = Files.createTempFile("visudo", ".json");
        Config.save(f);

        Modules.clear();
        Probe a2 = new Probe("a"); Modules.register(a2);
        assertTrue(Config.load(f));
        assertEquals(71, a2.key());
        Modules.setKey(a2, -1);
        assertEquals(-1, a2.key());
        assertFalse("no key means nothing is written", Config.toJson().getAsJsonObject("modules").getAsJsonObject("a").has("key"));
    }

    @Test public void invalidKeyInConfigIsSkipped() {
        Probe a = new Probe("a"); Modules.register(a);
        JsonObject root = JsonParser.parseString("{\"modules\":{\"a\":{\"key\":-5}}}").getAsJsonObject();
        assertEquals(1, Config.apply(root));
        assertEquals(-1, a.key());
        root = JsonParser.parseString("{\"modules\":{\"a\":{\"key\":\"G\"}}}").getAsJsonObject();
        Config.apply(root);
        assertEquals(-1, a.key());
    }
}
