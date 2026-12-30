package dev.visudo.test;

import dev.visudo.client.net.NetSquad;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Notices;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * Offline akkauntli botlar haqiqiy, modsiz vanilla serverda va tabiiy dunyoda. Server alohida jarayon bo'lib ishga tushadi:
 * jar yo'li {@code -Dvisudo.vanilla=...} bilan beriladi, berilmasa sinov o'tkazib yuboriladi.
 */
@SuppressWarnings("UnstableApiUsage")
public class OfflineBotsGameTest implements FabricClientGameTest {
    private static final int PORT = 25599;

    private interface Body {
        void run() throws Exception;
    }

    private final List<String> log = new CopyOnWriteArrayList<>();
    private final List<String> results = new ArrayList<>();
    private ClientGameTestContext context;
    private OutputStream console;
    private String me;

    @Override
    public void runTest(ClientGameTestContext ctx) {
        String jar = System.getProperty("visudo.vanilla", "");
        if (jar.isEmpty()) {
            System.out.println("VISUDO-NET skipped: no vanilla server jar");
            return;
        }
        context = ctx;
        Process server = null;
        try {
            Path dir = Files.createTempDirectory("vanilla");
            Files.writeString(dir.resolve("eula.txt"), "eula=true");
            Files.writeString(dir.resolve("server.properties"), "online-mode=false\nserver-port=" + PORT + "\nlevel-seed=" + System.getProperty("visudo.seed", "20261226")
                + "\nview-distance=8\nsimulation-distance=8\nspawn-protection=0\ndifficulty=normal\nmax-players=20\n");
            server = new ProcessBuilder(System.getProperty("java.home") + File.separator + "bin" + File.separator + "java", "-Xmx1500M", "-jar", jar, "nogui")
                .directory(dir.toFile()).redirectErrorStream(true).start();
            console = server.getOutputStream();
            BufferedReader in = new BufferedReader(new InputStreamReader(server.getInputStream(), StandardCharsets.UTF_8));
            Thread reader = new Thread(() -> in.lines().forEach(l -> {
                log.add(l);
                System.out.println("VANILLA " + l);
            }), "vanilla log");
            reader.setDaemon(true);
            reader.start();
            for (int i = 0; i < 600 && !logged("Done ("); i++) Thread.sleep(500);
            expect(logged("Done ("), "the vanilla server did not start");
            play();
        } catch (IOException | InterruptedException e) {
            results.add("server=FAIL(" + e + ")");
        } finally {
            if (server != null) server.destroy();
        }
        String summary = String.join(" | ", results);
        System.out.println("VISUDO-NET SUMMARY " + summary);
        if (summary.contains("=FAIL")) throw new AssertionError(summary);
    }

    private void play() {
        String address = "127.0.0.1:" + PORT;
        context.runOnClient(c -> ConnectScreen.startConnecting(new TitleScreen(), c, ServerAddress.parseString(address), new ServerData("vanilla", address, ServerData.Type.OTHER), false, null));
        boolean[] in = new boolean[1];
        for (int i = 0; i < 120 && !in[0]; i++) {
            context.waitTicks(10);
            context.runOnClient(c -> in[0] = c.player != null && c.level != null && c.level.hasChunkAt(c.player.blockPosition()));
        }
        expect(in[0], "I could not join the vanilla server");
        String[] name = new String[1];
        context.runOnClient(c -> name[0] = c.player.getName().getString());
        me = name[0];
        cmd("op " + me);
        cmd("time set 1000");
        cmd("gamerule advance_time false");
        cmd("gamerule spawn_mobs false");
        context.waitTicks(40);

        phase("join", this::join);
        phase("follow", this::follow);
        phase("guard", this::guard);
        phase("food", this::food);
        phase("gather", this::gather);
        phase("comeBack", this::comeBack);

        enable("offline-bots", false);
        context.waitTicks(40);
        cmd("list");
        context.waitTicks(20);
        phase("leave", () -> expect(last("players online").contains("There are 1 of"), "bots stayed: " + last("players online")));
        context.runOnClient(c -> {
            c.level.disconnect(net.minecraft.network.chat.Component.literal("test"));
            c.disconnect(new TitleScreen(), false);
        });
        context.waitTicks(20);
    }

    private void join() {
        set("offline-bots", "soni", "3");
        enable("offline-bots", true);
        int t = until(900, () -> NetSquad.rows().stream().filter(NetSquad.Row::playing).count() == 3);
        expect(t >= 0, "joined: " + playing());
        context.waitTicks(60);
        cmd("list");
        context.waitTicks(20);
        expect(last("players online").contains("There are 4 of"), last("players online"));
        context.takeScreenshot("70-offline-bots");
    }

    /** Tabiiy dunyoda uch marta 30-40 blok nariga ketaman, botlar yetib kelishi kerak. */
    private void follow() {
        for (int i = 0; i < 3; i++) {
            cmd("execute at " + me + " positioned ~" + (i == 1 ? -5 : 32) + " ~ ~" + (i == 1 ? 38 : 12) + " positioned over motion_blocking_no_leaves run tp " + me + " ~ ~ ~");
            context.waitTicks(40);
            int t = until(1200, () -> NetSquad.rows().stream().allMatch(r -> r.playing() && near(r) < 7));
            System.out.println("VISUDO-NET follow leg " + i + " " + t + " " + NetSquad.rows());
            expect(t >= 0, "leg " + i + ": " + NetSquad.rows());
        }
        expect(!logged("moved too quickly") && !logged("moved wrongly"), "the server did not like the movement: " + last("moved "));
        context.takeScreenshot("71-offline-follow");
    }

    private void guard() {
        cmd("effect give " + me + " minecraft:resistance 60 4");
        cmd("give @a[name=!" + me + "] minecraft:iron_sword");
        cmd("give @a[name=!" + me + "] minecraft:iron_chestplate");
        context.waitTicks(60);
        for (int i = 0; i < 5; i++) cmd("execute at " + me + " positioned ~" + (i * 4 - 8) + " ~ ~9 positioned over motion_blocking_no_leaves run summon minecraft:"
            + (i % 2 == 0 ? "zombie" : "skeleton") + " ~ ~ ~ {PersistenceRequired:1b,Tags:[\"foe\"],equipment:{head:{id:\"minecraft:iron_helmet\"}}}");
        context.waitTicks(60);
        context.takeScreenshot("72-offline-guard");
        int left = 1;
        for (int i = 0; i < 30 && left > 0; i++) {
            context.waitTicks(40);
            left = foes();
        }
        System.out.println("VISUDO-NET guard left=" + left + " " + NetSquad.rows());
        cmd("execute as @a[name=!" + me + "] run data get entity @s equipment.chest.id");
        context.waitTicks(20);
        expect(left == 0, left + " monsters are alive");
        expect(last("has the following entity data").contains("iron_chestplate"), "no armour on: " + last("has the following entity data"));
    }

    private int foes() {
        cmd("execute if entity @e[tag=foe]");
        context.waitTicks(10);
        String l = last("Test ");
        return l.contains("failed") ? 0 : Integer.parseInt(l.replaceAll(".*ount: (\\d+).*", "$1"));
    }

    /** Och qolgan bot nonini yeydi; noni yo'g'i hayvon ovlaydi. */
    private void food() {
        cmd("give Visudo_1 minecraft:bread 16");
        cmd("effect give @a[name=!" + me + "] minecraft:hunger 25 120");
        int low = until(900, () -> NetSquad.rows().stream().allMatch(r -> r.food() < 12 || r.name().equals("Visudo_1")));
        cmd("effect clear @a[name=!" + me + "]");
        for (int i = 0; i < 4; i++) cmd("execute at Visudo_2 positioned ~" + (i * 2 + 3) + " ~ ~4 positioned over motion_blocking_no_leaves run summon minecraft:cow");
        int t = until(1800, () -> NetSquad.rows().stream().allMatch(r -> r.food() > 14));
        System.out.println("VISUDO-NET food low=" + low + " full=" + t + " " + NetSquad.rows());
        expect(low >= 0, "they did not get hungry: " + NetSquad.rows());
        expect(t >= 0, "still hungry: " + NetSquad.rows());
    }

    private void gather() {
        cmd("kill @e[type=minecraft:item]");
        for (int[] at : new int[][] {{6, 0}, {-6, 3}, {2, 8}}) {
            cmd("execute at " + me + " positioned ~" + at[0] + " ~ ~" + at[1] + " positioned over motion_blocking_no_leaves run place feature minecraft:oak");
        }
        context.waitTicks(40);
        cmd("clear @a"); // oldingi bosqichdan qolgan narsalar sanalmasin
        expect(until(200, () -> NetSquad.rows().stream().mapToInt(NetSquad.Row::load).sum() == 0) >= 0, "bags were not cleared");
        int before = logsNear();
        context.runOnClient(c -> NetSquad.gather(Blocks.OAK_LOG));
        int t = until(1600, () -> NetSquad.rows().stream().mapToInt(NetSquad.Row::load).sum() >= 10);
        System.out.println("VISUDO-NET gather " + t + " logs near me " + before + " -> " + logsNear() + " " + NetSquad.rows());
        context.takeScreenshot("73-offline-gather");
        expect(t >= 0, "collected: " + NetSquad.rows());
        context.waitTicks(60);
        press("offline-bots", "narsalarni-berish");
        int[] logs = new int[1];
        int got = until(900, () -> {
            logs[0] = net.minecraft.client.Minecraft.getInstance().player.getInventory().countItem(Items.OAK_LOG);
            return logs[0] >= 4; // qolgani ko'chat va olma; tashlanganini boshqa bot ham olib qo'yishi mumkin
        });
        System.out.println("VISUDO-NET give " + got + " logs=" + logs[0]);
        expect(got >= 0, "I got " + logs[0] + " logs");
    }

    /** Halok bo'lgan va haydalgan (aloqasi uzilgan) bot o'zi qaytadi. */
    private void comeBack() {
        cmd("kill Visudo_2");
        cmd("kick Visudo_3 aloqa sinovi");
        context.waitTicks(20);
        expect(playing() < 3, "the kicked bot is still here");
        int t = until(1500, () -> NetSquad.rows().stream().allMatch(r -> r.playing() && r.health() > 0 && near(r) < 8));
        System.out.println("VISUDO-NET comeBack " + t + " " + NetSquad.rows());
        expect(t >= 0, "did not come back: " + NetSquad.rows());
    }

    // ---- yordamchilar ----

    /** Atrofimdagi (12 blok) dub yog'ochlari: botlar avval shularni olishi kerak. */
    private int logsNear() {
        return context.computeOnClient(c -> {
            int n = 0;
            for (var p : net.minecraft.core.BlockPos.withinManhattan(c.player.blockPosition(), 12, 8, 12)) if (c.level.getBlockState(p).is(Blocks.OAK_LOG)) n++;
            return n;
        });
    }

    private static double near(NetSquad.Row r) {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        return Math.sqrt(p.distanceToSqr(r.x(), r.y(), r.z()));
    }

    private int playing() {
        return context.computeOnClient(c -> (int) NetSquad.rows().stream().filter(NetSquad.Row::playing).count());
    }

    private void phase(String name, Body body) {
        String only = System.getProperty("visudo.phase", "");
        if (!only.isEmpty() && !name.equals("join") && !name.equals("leave") && !List.of(only.split("\\+")).contains(name)) return;
        try {
            body.run();
            results.add(name + "=ok");
        } catch (Throwable t) {
            results.add(name + "=FAIL(" + t.getMessage() + ")");
            System.out.println("VISUDO-NET " + name + " FAIL notices=" + Notices.visible(12));
            context.takeScreenshot("fail-" + name);
        }
        System.out.println("VISUDO-NET " + results.get(results.size() - 1));
    }

    private void cmd(String line) {
        try {
            console.write((line + "\n").getBytes(StandardCharsets.UTF_8));
            console.flush();
        } catch (IOException e) {
            throw new AssertionError("the vanilla server is gone: " + e);
        }
    }

    private boolean logged(String text) {
        return log.stream().anyMatch(l -> l.contains(text));
    }

    private String last(String text) {
        for (int i = log.size() - 1; i >= 0; i--) if (log.get(i).toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT))) return log.get(i);
        return "";
    }

    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private int until(int max, BooleanSupplier cond) {
        boolean[] ok = new boolean[1];
        for (int t = 0; t <= max; t += 10) {
            context.runOnClient(c -> ok[0] = cond.getAsBoolean());
            if (ok[0]) return t;
            if (t % 200 == 0 && t > 0) context.runOnClient(c -> System.out.println("VISUDO-NET rows " + NetSquad.rows() + " me " + c.player.position()));
            context.waitTicks(10);
        }
        return -1;
    }

    private void press(String module, String button) {
        context.runOnClient(c -> ((ActionSetting) Modules.get(module).setting(button)).run());
        context.waitTicks(2);
    }

    private void set(String module, String setting, String value) {
        context.runOnClient(c -> {
            if (!Modules.get(module).setting(setting).parse(value)) throw new AssertionError(module + "." + setting);
        });
    }

    private void enable(String module, boolean on) {
        context.runOnClient(c -> {
            Module m = Modules.get(module);
            if (m.isEnabled() != on && !Modules.setEnabled(m, on)) throw new AssertionError(module + " did not switch: " + Notices.visible(4));
        });
        context.waitTicks(5);
    }
}
