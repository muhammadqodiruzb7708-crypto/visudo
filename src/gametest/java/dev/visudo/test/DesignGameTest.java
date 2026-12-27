package dev.visudo.test;

import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.gui.MenuScreen;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Modules;
import dev.visudo.core.Profiles;
import dev.visudo.core.Setting;
import dev.visudo.core.Waypoints;
import dev.visudo.menu.Design;
import dev.visudo.menu.Theme;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Dizayn sahifalari, mavzular va sid xaritasi haqiqiy o'yinda: ekran rasmlari va tekshiruvlar. */
public class DesignGameTest implements FabricClientGameTest {
    private ClientGameTestContext context;
    private final List<String> results = new ArrayList<>();

    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void set(String module, String setting, String value) {
        context.runOnClient(c -> {
            Setting<?> s = Modules.get(module).setting(setting);
            if (s == null || !s.parse(value)) throw new AssertionError(module + "." + setting + " does not take " + value);
        });
    }

    private void on(String... modules) {
        context.runOnClient(c -> {
            for (String m : modules) if (!Modules.get(m).isEnabled() && !Modules.setEnabled(Modules.get(m), true)) throw new AssertionError(m);
        });
    }

    private void page(String theme, String page, String expand, String shot) {
        context.runOnClient(c -> {
            Design.get().pick(theme);
            if (expand != null) MenuScreen.expandForTest(expand);
            MenuScreen.openForTest(page);
            c.setScreen(new MenuScreen());
        });
        context.waitTicks(30);
        context.takeScreenshot(shot);
        context.runOnClient(c -> {
            expect(Theme.chosen().id().equals(theme), "theme " + Theme.chosen().id());
            c.setScreen(null);
        });
        context.waitTicks(2);
    }

    private void part(String name, Runnable body) {
        String only = System.getProperty("visudo.phase", "");
        if (!only.isEmpty() && !only.contains(name)) return;
        try {
            body.run();
            results.add(name + "=ok");
        } catch (Throwable t) {
            results.add(name + "=FAIL(" + t.getMessage() + ")");
            context.takeScreenshot("fail-" + name);
        }
        System.out.println("VISUDO-DESIGN " + results.getLast());
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        context = ctx;
        try (TestSingleplayerContext w = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(s -> {
            s.setSeed("4242");
            s.setAllowCommands(true);
            s.setGameMode(net.minecraft.client.gui.screens.worldselection.WorldCreationUiState.SelectedGameMode.CREATIVE);
        }).create()) {
            w.getClientWorld().waitForChunksRender();
            w.getServer().runCommand("time set 2000");
            w.getServer().runCommand("gamerule advance_time false");
            on("watermark", "coordinates", "stats", "keystrokes", "waypoints", "esp");
            ctx.waitTicks(40);
            part("pages", () -> {
                page("shafaq", null, "army", "70-menu-shafaq");
                page("olov", "design", null, "71-design-olov");
                page("lavanda", "design", null, "72-design-lavanda");
                page("ormon", "mod:army", null, "73-army-ormon");
                page("ametist", "mod:esp", null, "74-esp-ametist");
                page("anor", "mod:seed-map", null, "75-seed-anor");
                context.runOnClient(c -> {
                    Design.get().pick("tokio");
                    expect(Profiles.save("Sinov", Theme.chosen().id()), "profile not saved");
                });
                page("tokio", "profiles", null, "76-profiles-tokio");
                context.runOnClient(c -> {
                    expect(Profiles.list().stream().anyMatch(i -> i.name().equals("Sinov")), "no profile");
                    Profiles.delete("Sinov");
                });
                String[] info = new String[1];
                context.runOnClient(c -> info[0] = MenuScreen.frameInfo());
                System.out.println("VISUDO-DESIGN frame " + info[0]);
            });
            part("hud", () -> {
                for (String t : new String[] {"tong", "yoqut", "lavanda", "grafit"}) {
                    context.runOnClient(c -> Design.get().pick(t));
                    context.waitTicks(20);
                    context.takeScreenshot("77-hud-" + t);
                }
                context.runOnClient(c -> Design.get().setting("almashish").parse("Olam"));
                context.waitTicks(20);
                context.runOnClient(c -> expect(Theme.chosen().id().equals("ormon"), "overworld theme " + Theme.chosen().id()));
                context.runOnClient(c -> Design.get().resetAll());
            });
            part("seed", () -> seed(w));
            ctx.runOnClient(c -> Modules.setEnabled(Modules.get("army"), false));
            ctx.waitTicks(20);
        }
        String summary = String.join(" | ", results);
        System.out.println("VISUDO-DESIGN SUMMARY " + summary);
        if (summary.contains("=FAIL")) throw new AssertionError(summary);
    }

    /** Egasining o'zi inshootlar yonidan uchib o'tadi: ko'rganlaridan sid topilishi va kartada joylar chiqishi kerak. */
    private void seed(TestSingleplayerContext w) {
        on("seed-map");
        context.runOnClient(c -> Design.get().pick("shafaq"));
        int[][] at = {{648, 216}, {-536, 232}, {-680, -248}, {-840, -232}, {2424, -1000}, {-856, -1272}, {808, 8}, {-536, 808}, {184, 872}};
        String[] seed = new String[1];
        int[] clock = new int[1];
        int ticks = 0;
        for (int[] p : at) {
            for (int k = 0; k < 6 && seed[0] == null; k++) {
                double a = k * Math.PI / 3, r = k % 2 == 0 ? 16 : 9;
                double x = p[0] + Math.cos(a) * r, z = p[1] + Math.sin(a) * r;
                if (k == 0) { // "positioned over" faqat yuklangan joyda ishlaydi: avval balandga boradi
                    w.getServer().runCommand("execute in minecraft:overworld run tp @a " + p[0] + " 150 " + p[1]);
                    context.runOnClient(c -> c.player.getAbilities().flying = true);
                    context.waitTicks(20);
                    w.getClientWorld().waitForChunksRender();
                }
                w.getServer().runCommand(String.format(java.util.Locale.ROOT, "execute in minecraft:overworld positioned %.1f 0 %.1f positioned over motion_blocking run tp @a ~ ~%d ~ facing %d %d %d", x, z, k % 2 == 0 ? 9 : 5, p[0], 62, p[1]));
                context.runOnClient(c -> c.player.getAbilities().flying = true);
                if (k == 0) w.getClientWorld().waitForChunksRender();
                // server sekin bo'lsa ham bot (egasi) shu yerda 60 server tiki turadi
                w.getServer().runOnServer(s -> clock[0] = s.getTickCount());
                int from = clock[0];
                while (clock[0] - from < 60) {
                    context.waitTicks(5);
                    w.getServer().runOnServer(s -> clock[0] = s.getTickCount());
                }
                ticks += 60;
                context.runOnClient(c -> seed[0] = ArmyView.atlas().has("seed") ? ArmyView.atlas().get("seed").getAsString() : null);
            }
            context.runOnClient(c -> System.out.println("VISUDO-DESIGN atlas " + p[0] + " " + p[1] + " " + ArmyView.atlas().get("status") + " " + ArmyView.atlas().get("percent") + "% relics " + ArmyView.atlas().get("relics")));
            if (p == at[1]) {
                context.runOnClient(c -> c.gui.getChat().clearMessages(true));
                context.takeScreenshot("78-seed-search");
            }
            boolean[] low = new boolean[1];
            context.runOnClient(c -> low[0] = ArmyView.atlas().get("percent").getAsInt() >= 100);
            if (seed[0] != null || low[0]) break; // inshootlar yetarli
        }
        for (int k = 0; k < 18 && seed[0] == null; k++) { // sidning yuqori 16 biti uchun yana bir nechta biom
            w.getServer().runCommand("execute in minecraft:overworld run tp @a " + (k % 6 - 2) * 500 + " 160 " + (k / 6 * 600 + 1200));
            context.runOnClient(c -> c.player.getAbilities().flying = true);
            context.waitTicks(20);
            w.getClientWorld().waitForChunksRender();
            for (int i = 0; i < 3; i++) { // biom ichida yurgandagina yoziladi
                w.getServer().runCommand("execute in minecraft:overworld as @a at @s run tp @s ~20 ~ ~");
                context.waitTicks(12);
            }
            context.runOnClient(c -> seed[0] = ArmyView.atlas().has("seed") ? ArmyView.atlas().get("seed").getAsString() : null);
        }
        for (int i = 0; i < 60 && seed[0] == null; i++) { // hisob alohida oqimda ketadi
            context.waitTicks(20);
            context.runOnClient(c -> seed[0] = ArmyView.atlas().has("seed") ? ArmyView.atlas().get("seed").getAsString() : null);
        }
        System.out.println("VISUDO-DESIGN seed " + seed[0] + " after " + ticks + " ticks");
        context.waitTicks(30);
        context.runOnClient(c -> c.gui.getChat().clearMessages(true));
        context.takeScreenshot("79-seed-found");
        expect("4242".equals(seed[0]), "found " + seed[0]);
        context.runOnClient(c -> ((ActionSetting) Modules.get("seed-map").setting("kompasga-belgilash")).run());
        context.waitTicks(20);
        context.runOnClient(c -> expect(Waypoints.shared().get("stronghold") != null, "stronghold not marked"));
        context.runOnClient(c -> c.gui.getChat().clearMessages(true));
        context.takeScreenshot("80-stronghold-marked");
        System.out.println("VISUDO-DESIGN marked " + Waypoints.shared().get("stronghold") + " " + ArmyHub.debugUnits());
    }
}
