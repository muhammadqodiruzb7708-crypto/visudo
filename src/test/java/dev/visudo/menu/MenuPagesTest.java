package dev.visudo.menu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.ColorSetting;
import dev.visudo.core.Config;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Profiles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Menyuning sahifalari: dizayn, modul sozlamalari va profillar haqiqiy bosishlar bilan. */
public class MenuPagesTest {
    static final class Sample extends Module {
        final BoolSetting on = add(new BoolSetting("bor", "test", true));
        final IntSetting many = add(new IntSetting("many-things", "test", 5, 0, 10));
        final DoubleSetting part = add(new DoubleSetting("ulush", "test", 0.5, 0, 1).asPercent());
        final ChoiceSetting pick = add(new ChoiceSetting("supply", "test", "inventory", "inventory", "unlimited"));

        Sample() {
            super("sample-page", "Sinov uchun modul", Category.MISC);
            group("Ikkinchi", many, pick);
            showIf(on::get, many);
        }
    }

    /** Hech narsa chizmaydi, lekin yozuv va rang to'rtburchaklarini eslab qoladi. */
    static final class Probe implements Gfx {
        final List<String> texts = new ArrayList<>();
        final List<double[]> at = new ArrayList<>();

        @Override
        public void layer(int layer) {
        }

        @Override
        public void round(double x, double y, double w, double h, double r, int argb) {
        }

        @Override
        public void stroke(double x, double y, double w, double h, double r, double t, int argb) {
        }

        @Override
        public void gradient(double x, double y, double w, double h, double r, int top, int bottom) {
        }

        @Override
        public void gradient(double x, double y, double w, double h, double r, int[] stops) {
        }

        @Override
        public void clip(double x, double y, double w, double h) {
        }

        @Override
        public void unclip() {
        }

        @Override
        public void text(String s, double x, double centerY, double size, int argb, boolean bold) {
            texts.add(s);
            at.add(new double[] {x, centerY});
        }

        @Override
        public double width(String s, double size, boolean bold) {
            return s.length() * size * 0.5;
        }

        @Override
        public void icon(int id, double x, double y, double size, int argb) {
        }

        @Override
        public void logo(double x, double y, double size) {
        }
    }

    private Sample sample;
    private Design design;
    private MenuCore core;
    private MenuCore.State state;
    private Probe probe;
    private long clock = 1000;

    @Before
    public void open() {
        sample = (Sample) Modules.get("sample-page");
        if (sample == null) Modules.register(sample = new Sample());
        design = Design.get();
        if (design == null || Modules.get(Design.NAME) == null) Modules.register(design = new Design());
        design.resetAll();
        for (var s : sample.settings()) s.reset();
        sample.favorite(false);
        state = new MenuCore.State();
        core = new MenuCore(new ClientModel(() -> { }), state);
        frame();
    }

    @After
    public void close() {
        design.resetAll();
        design.apply(0);
        Theme.set(Theme.Look.DEFAULT);
    }

    private void frame() {
        for (int i = 0; i < 40; i++) {
            probe = new Probe();
            design.apply(clock);
            core.draw(probe, 1280, 720, clock += 50);
        }
    }

    private double[] find(String text) {
        int i = probe.texts.indexOf(text);
        assertTrue("menyuda yo'q: " + text + " " + probe.texts, i >= 0);
        return probe.at.get(i);
    }

    private void click(String text, int button) {
        double[] p = find(text);
        core.mouseDown(p[0] + 3, p[1], button);
        core.mouseUp(p[0] + 3, p[1], button);
        frame();
    }

    @Test
    public void pickingAThemeRecoloursEverything() {
        click("Dizayn", 0);
        click("Olov", 0);
        assertEquals("olov", Theme.chosen().id());
        assertEquals(Theme.palette("olov").hi(), ((ColorSetting) design.setting("urg'u")).get().intValue());
        click("Asl holatga", 0);
        assertEquals("bir marta bosish yetmaydi", "olov", Theme.chosen().id());
        click("Rostdanmi?", 0);
        assertEquals("visudo", Theme.chosen().id());
    }

    @Test
    public void changingAColourMakesTheThemeCustom() {
        click("Dizayn", 0);
        click("Urg'u", 0); // rang chiziqlari ochiladi
        double[] p = find("Urg'u");
        core.mouseDown(p[0] + 60, p[1] + 20 + 9, 0);
        core.mouseUp(p[0] + 60, p[1] + 20 + 9, 0);
        frame();
        assertEquals("maxsus", Theme.chosen().id());
        assertNotEquals(Theme.VISUDO.hi(), Theme.chosen().hi());
        assertTrue(probe.texts.contains("Maxsus"));
    }

    @Test
    public void moduleHasItsOwnPage() {
        state.open("mod:sample-page");
        frame();
        assertTrue(probe.texts.contains("Ikkinchi"));
        assertTrue("sozlama nomi o'zbekcha", probe.texts.contains("Material"));
        assertTrue(probe.texts.contains("50%"));
        click("Cheksiz", 0);
        assertEquals("unlimited", sample.pick.get());
        assertTrue(probe.texts.contains("Many things"));
        click("Bor", 0);
        assertFalse(sample.on.get());
        assertFalse("bog'liq sozlama yashirinadi", probe.texts.contains("Many things"));
        core.key(MenuCore.K_ESC, false);
        frame();
        assertTrue("Esc bosh sahifaga qaytaradi", probe.texts.contains("Sample Page"));
        assertFalse(probe.texts.contains("Ikkinchi"));
    }

    @Test
    public void exactValueCanBeTyped() {
        state.open("mod:sample-page");
        frame();
        click("50%", 0);
        core.typed("8");
        core.typed("2");
        core.key(MenuCore.K_ENTER, false);
        assertEquals(0.82, sample.part.get(), 1e-9);
        frame();
        click("5", 0);
        core.typed("99");
        core.key(MenuCore.K_ENTER, false);
        assertEquals("chegaradan oshmaydi", 10, sample.many.get().intValue());
        frame();
        click("10", 1);
        assertEquals("o'ng tugma asl qiymatga qaytaradi", 5, sample.many.get().intValue());
    }

    @Test
    public void favouritesAndProfilesAreKept() throws Exception {
        sample.favorite(true);
        assertTrue(Config.toJson().getAsJsonObject("modules").getAsJsonObject("sample-page").get("favorite").getAsBoolean());
        Path dir = Files.createTempDirectory("visudo-profiles");
        Profiles.directory(dir);
        sample.many.set(9);
        design.pick("anor");
        design.apply(clock);
        click("Profillar", 0);
        click("Hozirgi holatni saqlash", 0);
        assertEquals(1, Profiles.list().size());
        assertEquals("anor", Profiles.list().get(0).theme());
        sample.many.set(1);
        design.pick("ormon");
        Modules.setEnabled(sample, true);
        frame();
        click("Yoqish", 0);
        assertEquals(9, sample.many.get().intValue());
        assertEquals("anor", Theme.chosen().id());
        assertFalse("profilda o'chiq bo'lgani o'chadi", sample.isEnabled());
        click("O'chirish", 0);
        assertEquals("tasdiqsiz o'chmaydi", 1, Profiles.list().size());
        click("Rostdanmi? Yana bosing", 0);
        assertEquals(0, Profiles.list().size());
        Profiles.directory(null);
    }

    @Test
    public void themeFollowsTheWorld() {
        design.setting("almashish").parse("Olam");
        design.surroundings("nether", false);
        design.apply(0);
        assertEquals("olov", Theme.chosen().id());
        design.surroundings("overworld", false);
        design.apply(0);
        assertEquals("ormon", Theme.chosen().id());
        design.setting("almashish").parse("Kun-tun");
        design.surroundings("overworld", true);
        design.apply(0);
        assertEquals("tokio", Theme.chosen().id());
        design.pick("grafit"); // qo'lda tanlash avtomatikani o'chiradi
        design.apply(0);
        assertEquals("grafit", Theme.chosen().id());
    }
}
