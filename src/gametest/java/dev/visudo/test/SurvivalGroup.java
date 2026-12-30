package dev.visudo.test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.visudo.army.ColumnCodec;
import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/**
 * Group 16: units that play survival by themselves. Two workers join empty-handed. One has to find a tree, make a
 * table and wooden tools, then stone tools; the other starts with stone tools and has to see an iron ore
 * on the side of a hill and follow the vein inwards (units do not know what is inside rock). Afterwards the web console is asked for the same facts (units, bag, milestones, map), the explored map must
 * grow when the owner walks far away, and the units must come back (with their things) after the module is turned off
 * and on. Every part is a phase: a failure is recorded and the next phase still runs.
 */
@SuppressWarnings("UnstableApiUsage")
final class SurvivalGroup {
    private interface Body {
        void run() throws Exception;
    }

    private final ClientGameTestContext context;
    private final Consumer<String> cmd;
    private final int ax;
    private final int ay;
    private final int az;
    private final List<String> results = new ArrayList<>();
    private String me = "";
    private String idA = "";
    private String idB = "";

    private SurvivalGroup(ClientGameTestContext context, Consumer<String> cmd, int ax, int ay, int az) {
        this.context = context;
        this.cmd = cmd;
        this.ax = ax;
        this.ay = ay;
        this.az = az;
    }

    /** Runs the group and returns its one-line summary; the caller fails the test when it holds "=FAIL". */
    static String run(ClientGameTestContext context, Consumer<String> cmd, int ax, int ay, int az) {
        String result = new SurvivalGroup(context, cmd, ax, ay, az).all();
        ReflDump.last();
        return result;
    }

    // ---- plumbing ----

    private void log(String s) {
        System.out.println("VISUDO-SURV " + s);
    }

    private void phase(String name, Body body) {
        try {
            body.run();
            results.add(name + "=ok");
            log(name + " OK");
        } catch (Throwable t) {
            String m = t.getClass().getSimpleName() + ": " + t.getMessage();
            if (m.length() > 300) m = m.substring(0, 300);
            results.add(name + "=FAIL(" + m + ")");
            log(name + " FAIL " + m);
        }
    }

    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    @SuppressWarnings("unchecked")
    private <T> T client(Function<Minecraft, T> f) {
        Object[] out = new Object[1];
        context.runOnClient(c -> out[0] = f.apply(c));
        return (T) out[0];
    }

    private int until(int max, BooleanSupplier cond) {
        for (int t = 0; t <= max; t += 10) {
            boolean ok = client(c -> cond.getAsBoolean());
            if (ok) return t;
            context.waitTicks(10);
        }
        return -1;
    }

    private void submit(String json) {
        String[] err = new String[1];
        context.runOnClient(c -> {
            try {
                ArmyHub.submit(JsonParser.parseString(json).getAsJsonObject());
            } catch (RuntimeException e) {
                err[0] = e.getMessage();
            }
        });
        if (err[0] != null) throw new AssertionError("command refused: " + err[0] + " <- " + json);
    }

    private void armyOn(boolean on) {
        context.runOnClient(c -> {
            Module m = Modules.get("army");
            if (m == null) throw new AssertionError("army module missing");
            boolean ok = Modules.setEnabled(m, on);
            if (on && !ok) throw new AssertionError("army module did not turn on");
        });
    }

    private void tp(double x, double z) {
        cmd.accept(String.format(Locale.ROOT, "tp %s %.1f %d %.1f", me, x, ay, z));
    }

    /** The survival rows of the hub: id, role, goal, order, milestones, bag, x, y, z, alive, stage, label, name. */
    private static List<String[]> rows() {
        List<String[]> out = new ArrayList<>();
        for (String line : ArmyHub.debugSurvival()) {
            String[] f = line.split(",", -1);
            if (f.length >= 13) out.add(f);
        }
        return out;
    }

    private static String[] row(String id) {
        for (String[] f : rows()) if (f[0].equals(id)) return f;
        return null;
    }

    private static boolean has(String id, String milestone) {
        String[] f = row(id);
        if (f == null) return false;
        for (String m : f[4].split("\\+")) if (m.equals(milestone)) return true;
        return false;
    }

    private static int bag(String id, String key) {
        String[] f = row(id);
        if (f == null) return 0;
        for (String kv : f[5].split(";")) {
            String[] p = kv.split("=");
            if (p.length == 2 && p[0].equals(key)) return Integer.parseInt(p[1]);
        }
        return 0;
    }

    private static String brief(String[] f) {
        return f == null ? "-" : f[0] + ":" + f[3] + "/" + f[10] + "/" + f[11] + " ms=" + f[4] + " bag=" + f[5] + " at " + f[6] + "," + f[7] + "," + f[8];
    }

    private static String http(String url, String key, int[] status) throws IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(4000);
        c.setReadTimeout(8000);
        if (key != null) c.setRequestProperty("X-Token", key);
        status[0] = c.getResponseCode();
        java.io.InputStream in = status[0] >= 400 ? c.getErrorStream() : c.getInputStream();
        return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private String get(String path) throws IOException {
        int[] code = new int[1];
        String body = http("http://127.0.0.1:" + ArmyHub.webPort() + path, ArmyHub.webToken(), code);
        if (code[0] != 200) throw new IOException("GET " + path + " answered " + code[0]);
        return body;
    }

    private JsonObject state() throws IOException {
        return JsonParser.parseString(get("/api/state")).getAsJsonObject();
    }

    // ---- the scene ----

    private void tree(int x, int z) {
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:oak_leaves[persistent=true]", x - 2, ay + 3, z - 2, x + 2, ay + 5, z + 2));
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:oak_log", x, ay, z, x, ay + 4, z));
    }

    /** Trees in the north-west, a low stone outcrop in the north-east, a hill in the south-east with an iron vein: one block shows on its face, two are behind it. */
    private void scene() {
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:air", ax - 2, ay, az - 14, ax + 26, ay + 9, az + 14));
        tree(ax + 3, az - 9);
        tree(ax + 7, az - 10);
        tree(ax + 11, az - 9);
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:stone", ax + 15, ay, az - 9, ax + 20, ay + 2, az - 4));
        cmd.accept(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:stone", ax + 14, ay, az + 2, ax + 21, ay + 5, az + 9));
        cmd.accept(String.format(Locale.ROOT, "setblock %d %d %d minecraft:iron_ore", ax + 14, ay + 1, az + 6));
        cmd.accept(String.format(Locale.ROOT, "setblock %d %d %d minecraft:iron_ore", ax + 15, ay + 1, az + 6));
        cmd.accept(String.format(Locale.ROOT, "setblock %d %d %d minecraft:iron_ore", ax + 15, ay + 1, az + 5));
    }

    private int ironOre() {
        Minecraft c = Minecraft.getInstance();
        int n = 0;
        for (int x = ax + 14; x <= ax + 21; x++) {
            for (int y = ay; y <= ay + 5; y++) {
                for (int z = az + 2; z <= az + 9; z++) {
                    if (c.level.getBlockState(new BlockPos(x, y, z)).is(Blocks.IRON_ORE)) n++;
                }
            }
        }
        return n;
    }

    private int logs() {
        Minecraft c = Minecraft.getInstance();
        int n = 0;
        for (int x : new int[] {ax + 3, ax + 7, ax + 11}) {
            for (int y = ay; y <= ay + 4; y++) {
                int z = x == ax + 3 ? az - 9 : x == ax + 7 ? az - 10 : az - 9;
                if (c.level.getBlockState(new BlockPos(x, y, z)).is(Blocks.OAK_LOG)) n++;
            }
        }
        return n;
    }

    // ---- the group ----

    private String all() {
        me = client(c -> c.player.getName().getString());
        cmd.accept("kill @e[type=!minecraft:player]");
        cmd.accept("difficulty peaceful");
        cmd.accept("clear " + me);
        cmd.accept("effect give " + me + " minecraft:resistance 3000 4 true");
        tp(ax + 0.5, az + 0.5);
        context.waitTicks(20);
        scene();
        context.waitTicks(20);
        armyOn(true);
        context.waitTicks(20);

        phase("ladder", this::ladder);
        phase("web", this::web);
        phase("blocks", this::blocks);
        phase("rpc", this::rpc);
        phase("mapGrows", this::mapGrows);
        phase("rejoin", this::rejoin);

        String summary = String.join(" | ", results);
        System.out.println("VISUDO-SURV SUMMARY " + summary);
        context.takeScreenshot("26-survival");
        try {
            submit("{\"type\":\"disband\",\"units\":\"all\"}");
        } catch (RuntimeException | AssertionError e) {
            log("cleanup refused: " + e.getMessage());
        }
        context.waitTicks(30);
        armyOn(false);
        context.waitTicks(20);
        cmd.accept("effect clear " + me);
        cmd.accept("difficulty normal");
        return summary;
    }

    /** Two empty-handed workers: A makes wooden and stone tools from a tree, B finds the iron it can see and follows the vein, with stone tools in the bag. */
    private void ladder() {
        submit("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":1,\"survive\":true,\"goal\":\"stone\"}");
        context.waitTicks(10);
        submit("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":1,\"survive\":true,\"goal\":\"iron\"}");
        context.waitTicks(30);
        List<String[]> rs = rows();
        expect(rs.size() == 2, "two survival units expected: " + ArmyHub.debugSurvival());
        for (String[] f : rs) {
            if (f[2].equals("stone")) idA = f[0];
            else if (f[2].equals("iron")) idB = f[0];
        }
        expect(!idA.isEmpty() && !idB.isEmpty(), "goals not found: " + ArmyHub.debugSurvival());
        String nameB = row(idB)[12];
        int logsBefore = client(c -> logs());
        int oreBefore = client(c -> ironOre());
        expect(logsBefore == 15 && oreBefore == 3, "scene is wrong: logs=" + logsBefore + " ore=" + oreBefore);
        // empty-handed at the start: nothing in the bag of A
        expect(bag(idA, "log") + bag(idA, "plank") == 0, "A should start with nothing: " + brief(row(idA)));
        // B gets what a worker would have made already (stone tools, a table, a furnace, fuel) but no iron
        for (String item : new String[] {"stone_pickaxe", "stone_axe", "stone_sword", "crafting_table", "furnace", "stick 8", "oak_planks 16", "cobblestone 32"}) {
            cmd.accept("give " + nameB + " minecraft:" + item);
        }
        long start = 0;
        int tA = -1, tB = -1;
        for (int t = 0; t <= 4800; t += 10) {
            context.waitTicks(10);
            start = t;
            boolean a = client(c -> has(idA, "stone_tools"));
            boolean b = client(c -> has(idB, "iron"));
            if (a && tA < 0) {
                tA = t;
                log("A has stone tools after " + t + " ticks: " + brief(row(idA)));
                context.takeScreenshot("27-survival-stone-tools");
            }
            if (b && tB < 0) {
                tB = t;
                log("B has iron after " + t + " ticks: " + brief(row(idB)));
            }
            if (t % 300 == 0) log("t=" + t + " A " + brief(row(idA)) + " | B " + brief(row(idB)) + " | logs=" + client(c -> logs()) + " ore=" + client(c -> ironOre()));
            if (tA >= 0 && tB >= 0) break;
        }
        int logsAfter = client(c -> logs());
        int oreAfter = client(c -> ironOre());
        log("ladder end t=" + start + " A=" + tA + " B=" + tB + " logs " + logsBefore + "->" + logsAfter + " ore " + oreBefore + "->" + oreAfter
            + " A: " + brief(row(idA)) + " | B: " + brief(row(idB)));
        context.takeScreenshot("28-survival-end");
        expect(logsAfter < logsBefore, "nobody cut a tree");
        expect(tA >= 0, "A did not get stone tools: " + brief(row(idA)));
        expect(oreAfter < oreBefore, "nobody dug out the iron ore");
        expect(tB >= 0, "B did not get iron: " + brief(row(idB)));
    }

    /** The web console says the same as the game: units, bag, milestones, files of the 3D map and the first chunks. */
    private void web() throws IOException {
        for (String f : new String[] {"/index.html", "/app.js", "/app.css", "/tex.js", "/gl.js", "/ents.js", "/map3d.js", "/blocks.js", "/res.js"}) {
            String body = get(f);
            expect(body.length() > (f.equals("/res.js") ? 200 : 800), f + " is too short: " + body.length()); // res.js is a tiny helper
        }
        JsonObject s = state();
        JsonArray us = s.getAsJsonArray("units");
        int surv = 0;
        for (JsonElement e : us) {
            JsonObject u = e.getAsJsonObject();
            if (!u.has("surv") || !u.get("surv").getAsBoolean()) continue;
            surv++;
            expect(u.has("ms") && u.has("inv") && u.has("goal") && u.has("stage"), "survival fields missing: " + u);
            expect(u.has("yaw") && u.has("food"), "yaw/food missing: " + u);
        }
        expect(surv == 2, "two units should be surviving in the state: " + us);
        expect(s.getAsJsonObject("owner").has("yaw"), "owner yaw missing");
        JsonObject map = JsonParser.parseString(get("/api/map?v=0&p=0&e=0")).getAsJsonObject();
        int n = map.getAsJsonArray("chunks").size();
        log("web units=" + us.size() + " surviving=" + surv + " chunksInState=" + s.get("chunks").getAsInt() + " firstPage=" + n);
        expect(n > 0, "the first page of the map is empty");
        expect(s.get("chunks").getAsInt() > 0, "no explored chunks");
    }

    private static byte[] httpBytes(String url, String key, int[] status) throws IOException {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) java.net.URI.create(url).toURL().openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(4000);
        c.setReadTimeout(8000);
        if (key != null) c.setRequestProperty("X-Token", key);
        status[0] = c.getResponseCode();
        java.io.InputStream in = status[0] >= 400 ? c.getErrorStream() : c.getInputStream();
        return in == null ? new byte[0] : in.readAllBytes();
    }

    /** What the 3D map needs: the game's own blockstates, models and textures over /api/res, and a block page that decodes. */
    private void blocks() throws IOException {
        String base = "http://127.0.0.1:" + ArmyHub.webPort();
        String key = ArmyHub.webToken();
        String bs = get("/api/res?p=assets/minecraft/blockstates/grass_block.json");
        expect(bs.contains("variants"), "grass_block blockstate looks wrong: " + bs.substring(0, Math.min(120, bs.length())));
        String md = get("/api/res?p=assets/minecraft/models/block/cube_all.json");
        expect(md.contains("parent"), "cube_all model looks wrong: " + md.substring(0, Math.min(120, md.length())));
        int[] code = new int[1];
        byte[] png = httpBytes(base + "/api/res?p=assets/minecraft/textures/block/grass_block_top.png", key, code);
        expect(code[0] == 200 && png.length > 80 && png[1] == 'P' && png[2] == 'N' && png[3] == 'G', "grass_block_top.png: code " + code[0] + " len " + png.length);
        httpBytes(base + "/api/res?p=assets/minecraft/textures/block/../../../secret.png", key, code);
        expect(code[0] >= 400, "a path with .. was served: " + code[0]);
        httpBytes(base + "/api/res?p=assets/minecraft/textures/entity/zombie/zombie.png", key, code);
        expect(code[0] >= 400, "an entity texture was served: " + code[0]);
        httpBytes(base + "/api/res?p=assets/minecraft/blockstates/grass_block.json", null, code);
        expect(code[0] == 401 || code[0] == 403, "/api/res without a key answered " + code[0]);

        JsonObject map = JsonParser.parseString(get("/api/map?v=0&p=0&e=0&s=0")).getAsJsonObject();
        int sFrom = map.get("sFrom").getAsInt();
        JsonArray spal = map.getAsJsonArray("spal");
        expect(spal.size() > 0, "no block states in the page");
        boolean grass = false;
        for (JsonElement e : spal) if (e.getAsString().startsWith("minecraft:grass_block")) grass = true;
        expect(grass, "grass_block is not in the state palette: " + spal);
        int total = sFrom + spal.size();
        int blocks = 0;
        int withTint = 0;
        for (JsonElement ce : map.getAsJsonArray("chunks")) {
            JsonObject ch = ce.getAsJsonObject();
            if (!ch.has("b")) continue;
            byte[] hb = java.util.Base64.getDecoder().decode(ch.get("h").getAsString());
            int[] tops = new int[256];
            for (int i = 0; i < 256; i++) tops[i] = (short) (((hb[i * 2] & 0xFF) << 8) | (hb[i * 2 + 1] & 0xFF));
            int[][] cols;
            try {
                cols = ColumnCodec.decode(ColumnCodec.inflate(java.util.Base64.getDecoder().decode(ch.get("b").getAsString())), tops);
            } catch (java.util.zip.DataFormatException | RuntimeException ex) {
                throw new AssertionError("a block column page does not decode: " + ex);
            }
            for (int[] col : cols) {
                for (int i = 0; i < col.length; i += 2) {
                    blocks++;
                    expect(col[i] >= -64 && col[i] <= 330, "a block at y=" + col[i]);
                    expect(col[i + 1] >= 0 && col[i + 1] <= total, "state " + col[i + 1] + " outside 0.." + total);
                }
            }
            if (ch.has("tc") && ch.getAsJsonArray("tc").size() == 3) withTint++;
        }
        log("blocks states=" + spal.size() + " blocks=" + blocks + " tinted=" + withTint);
        expect(blocks > 500, "too few visible blocks in the first page: " + blocks);
        expect(withTint > 0, "no biome tints in the page");
    }

    private String rpcCall(String json) {
        context.runOnClient(c -> ClientArmy.debugRpc(json));
        int t = until(300, () -> ClientArmy.debugText() != null);
        expect(t >= 0, "no answer over the game connection to " + json);
        return client(c -> ClientArmy.debugText());
    }

    /** The same questions the web page asks, over the game connection (what a page does when the army lives on a server). */
    private void rpc() {
        String hello = rpcCall("{\"op\":\"hello\"}");
        expect(hello.startsWith("ok") && hello.contains("\"running\":true") && hello.contains("\"allowed\":true"), "hello: " + hello);
        String st = rpcCall("{\"op\":\"state\"}");
        expect(st.startsWith("ok") && st.contains("\"units\""), "state: " + st.substring(0, Math.min(200, st.length())));
        String mp = rpcCall("{\"op\":\"map\",\"v\":0,\"p\":0,\"e\":0,\"s\":0}");
        expect(mp.startsWith("ok") && mp.contains("\"spal\"") && mp.contains("\"chunks\""), "map: " + mp.substring(0, Math.min(200, mp.length())));
        String sub = rpcCall("{\"op\":\"submit\",\"cmd\":{\"type\":\"select\",\"mode\":\"clear\"}}");
        expect(sub.startsWith("ok"), "submit: " + sub);
        String bad = rpcCall("{\"op\":\"submit\",\"cmd\":{\"type\":\"nonsense\"}}");
        expect(bad.startsWith("fail"), "a bad command was accepted: " + bad);
        String unknown = rpcCall("{\"op\":\"launch\"}");
        expect(unknown.startsWith("fail"), "an unknown op was accepted: " + unknown);
        log("rpc over the game connection ok (" + mp.length() + " chars of map)");
    }

    /** The explored area grows when the owner (and the units around) get to new ground. */
    private void mapGrows() throws IOException {
        int before = state().get("chunks").getAsInt();
        long verBefore = state().get("mapVer").getAsLong();
        tp(ax + 150.5, az + 0.5);
        context.waitTicks(100);
        int after = state().get("chunks").getAsInt();
        long verAfter = state().get("mapVer").getAsLong();
        log("mapGrows chunks " + before + "->" + after + " ver " + verBefore + "->" + verAfter);
        tp(ax + 0.5, az + 0.5);
        context.waitTicks(40);
        expect(after > before, "the explored map did not grow: " + before + " -> " + after);
        expect(verAfter > verBefore, "the map version did not move");
    }

    /** Module off and on: the units leave and come back, keep what they carry and carry on playing survival. */
    private void rejoin() {
        int pickA = client(c -> bag(idA, "cobble"));
        boolean toolsA = client(c -> has(idA, "stone_tools"));
        armyOn(false);
        context.waitTicks(40);
        armyOn(true);
        int t = until(600, () -> rows().size() == 2 && row(idA) != null && row(idA)[3].equals("survive") && row(idB) != null && row(idB)[3].equals("survive")
            && row(idA)[9].equals("true") && row(idB)[9].equals("true"));
        log("rejoin ticks=" + t + " A=" + brief(row(idA)) + " | B=" + brief(row(idB)) + " cobbleBefore=" + pickA);
        expect(t >= 0, "the survival units did not come back playing: " + ArmyHub.debugSurvival());
        context.waitTicks(40);
        expect(!toolsA || has(idA, "stone_tools"), "A lost its tools: " + brief(row(idA)));
        expect(has(idB, "iron") || bag(idB, "raw_iron") + bag(idB, "iron") > 0, "B lost its iron: " + brief(row(idB)));
    }
}
