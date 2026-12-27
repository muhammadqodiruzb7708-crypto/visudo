package dev.visudo.test;

import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.visudo.client.army.ArmyHub;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Armiya chizma quradi: ikki qavatli uy (eshik, karavot, mash'ala, zina, sandiq, qum) aynan chizmadagidek chiqishi va
 * aynan kerakli material ketishi; eshiksiz baland minora; o'rtada bekor qilish va davom ettirish; material kutish.
 */
@SuppressWarnings("UnstableApiUsage")
public class BlueprintGameTest implements FabricClientGameTest {
    private static final int Y = 101;

    private interface Body {
        void run() throws Exception;
    }

    private ClientGameTestContext context;
    private Consumer<String> cmd;
    private final List<String> results = new ArrayList<>();
    /** Navbatdagi chizma: (x, y, z) -> holat. */
    private final Map<BlockPos, String> cells = new LinkedHashMap<>();

    // ---- .litematic yozish ----

    private static void named(DataOutputStream o, int type, String name) throws IOException {
        o.writeByte(type);
        o.writeUTF(name);
    }

    private static void vector(DataOutputStream o, String name, int x, int y, int z) throws IOException {
        named(o, 10, name);
        int[] v = {x, y, z};
        for (int i = 0; i < 3; i++) {
            named(o, 3, "xyz".substring(i, i + 1));
            o.writeInt(v[i]);
        }
        o.writeByte(0);
    }

    private void save(String name, int w, int h, int l) throws IOException {
        List<String> palette = new ArrayList<>(List.of("minecraft:air"));
        for (String s : cells.values()) if (!palette.contains(s)) palette.add(s);
        int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(palette.size() - 1));
        long[] data = new long[(w * h * l * bits + 63) / 64];
        cells.forEach((p, s) -> {
            int i = (p.getY() * l + p.getZ()) * w + p.getX(), id = palette.indexOf(s);
            for (int b = 0; b < bits; b++) if ((id >> b & 1) != 0) data[(i * bits + b) / 64] |= 1L << ((i * bits + b) % 64);
        });
        Path file = FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("schematics").resolve(name + ".litematic");
        Files.createDirectories(file.getParent());
        try (DataOutputStream o = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(file)))) {
            named(o, 10, "");
            named(o, 10, "Regions");
            named(o, 10, "main");
            vector(o, "Position", 0, 0, 0);
            vector(o, "Size", w, h, l);
            named(o, 9, "BlockStatePalette");
            o.writeByte(10);
            o.writeInt(palette.size());
            for (String s : palette) {
                int at = s.indexOf('[');
                named(o, 8, "Name");
                o.writeUTF(at < 0 ? s : s.substring(0, at));
                if (at >= 0) {
                    named(o, 10, "Properties");
                    for (String kv : s.substring(at + 1, s.length() - 1).split(",")) {
                        named(o, 8, kv.substring(0, kv.indexOf('=')));
                        o.writeUTF(kv.substring(kv.indexOf('=') + 1));
                    }
                    o.writeByte(0);
                }
                o.writeByte(0);
            }
            named(o, 12, "BlockStates");
            o.writeInt(data.length);
            for (long v : data) o.writeLong(v);
            o.writeByte(0);
            o.writeByte(0);
            o.writeByte(0);
        }
    }

    private void put(int x, int y, int z, String state) {
        cells.put(new BlockPos(x, y, z), "minecraft:" + state);
    }

    /** 7x9x7: tosh pol, bruschatka devor, o'rtada taxta qavat, tepada yarim blokli tom. */
    private void house() {
        cells.clear();
        for (int x = 0; x < 7; x++) for (int z = 0; z < 7; z++) {
            put(x, 0, z, "stone");
            for (int y = 1; y < 8; y++) if (x == 0 || x == 6 || z == 0 || z == 6) put(x, y, z, "cobblestone");
            if (x > 0 && x < 6 && z > 0 && z < 6) put(x, 4, z, "oak_planks");
            put(x, 8, z, "oak_slab[type=bottom,waterlogged=false]");
        }
        put(3, 1, 0, "oak_door[facing=south,half=lower,hinge=left,open=false,powered=false]");
        put(3, 2, 0, "oak_door[facing=south,half=upper,hinge=left,open=false,powered=false]");
        put(0, 2, 3, "glass");
        put(6, 6, 3, "glass");
        put(1, 2, 5, "wall_torch[facing=east]");
        put(1, 1, 1, "chest[facing=south,type=single,waterlogged=false]");
        put(5, 1, 4, "red_bed[facing=south,occupied=false,part=foot]");
        put(5, 1, 5, "red_bed[facing=south,occupied=false,part=head]");
        put(4, 1, 1, "sand");
        put(5, 1, 1, "oak_stairs[facing=west,half=bottom,shape=straight,waterlogged=false]");
        put(3, 5, 3, "oak_slab[type=double,waterlogged=false]");
    }

    /** 5x13x5 eshiksiz g'isht minora, ichi bo'sh. */
    private void tower() {
        cells.clear();
        for (int y = 0; y < 13; y++) for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) {
            if (y == 12 || x == 0 || x == 4 || z == 0 || z == 4) put(x, y, z, "bricks");
        }
    }

    // ---- yordamchilar ----

    private void phase(String name, Body body) {
        try {
            body.run();
            results.add(name + "=ok");
        } catch (Throwable t) {
            results.add(name + "=FAIL(" + t.getMessage() + ")");
            System.out.println("VISUDO-PLAN " + name + " FAIL units=" + ArmyHub.debugUnits());
        }
    }

    private int until(int max, BooleanSupplier cond) {
        boolean[] ok = new boolean[1];
        for (int t = 0; t <= max; t += 20) {
            context.runOnClient(c -> ok[0] = cond.getAsBoolean());
            if (ok[0]) return t;
            if (t % 1000 == 0) System.out.println("VISUDO-PLAN t=" + t + " " + ArmyHub.debugUnits());
            if (t % 1000 == 0) context.runOnClient(c -> System.out.println("VISUDO-PLAN wrong now " + wrong(lastX, lastZ).stream().limit(12).toList()));
            context.waitTicks(20);
        }
        return -1;
    }

    private void submit(String json) {
        String[] err = new String[1];
        context.runOnClient(c -> {
            try {
                ArmyHub.submit(JsonParser.parseString(json).getAsJsonObject());
            } catch (RuntimeException e) {
                err[0] = String.valueOf(e.getMessage());
            }
        });
        if (err[0] != null) throw new AssertionError("command refused: " + err[0]);
    }

    private static BlockState state(String s) {
        try {
            return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, s, false).blockState();
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException(s, e);
        }
    }

    /** Chizmadan farq qiladigan kataklar (klient oynasida). */
    private List<String> wrong(int ox, int oz) {
        List<String> out = new ArrayList<>();
        cells.forEach((p, s) -> {
            BlockState have = Minecraft.getInstance().level.getBlockState(p.offset(ox, Y, oz));
            if (have != state(s)) out.add(p.toShortString() + " " + s + " -> " + have);
        });
        return out;
    }

    private int leftovers(int ox, int oz) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(ox - 8, Y, oz - 8, ox + 16, Y + 20, oz + 16)) {
            if (Minecraft.getInstance().level.getBlockState(p).is(Blocks.COARSE_DIRT)) n++;
        }
        return n;
    }

    private int items() {
        int n = 0;
        var inv = Minecraft.getInstance().player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            n += s.getCount();
        }
        return n;
    }

    private void expectBuilt(String what, int ox, int oz, int max) {
        int t = until(max, () -> wrong(ox, oz).isEmpty());
        String[] note = {""};
        context.runOnClient(c -> note[0] = wrong(ox, oz).size() + " wrong: " + wrong(ox, oz).stream().limit(4).toList());
        System.out.println("VISUDO-PLAN " + what + " ticks=" + t + " cells=" + cells.size() + " " + note[0]);
        if (t < 0) throw new AssertionError(note[0]);
    }

    private void expectClean(int ox, int oz) {
        if (until(400, () -> leftovers(ox, oz) == 0) < 0) throw new AssertionError("scaffold blocks are left");
    }

    private int lastX, lastZ;

    private void mission(String file, int ox, int oz, int workers) {
        lastX = ox;
        lastZ = oz;
        submit("{\"type\":\"mission\",\"preset\":\"schematic\",\"file\":\"" + file + "\",\"at\":[" + ox + "," + Y + "," + oz + "],\"workers\":" + workers + "}");
    }

    private void army(boolean on) {
        context.runOnClient(c -> {
            Module m = Modules.get("army");
            // bu sinov ishchining materialni kutishini tekshiradi; o'zi izlab topishi CorpsGameTest da
            m.setting("material-topish").parse("false");
            if (Modules.setEnabled(m, on) != on && on) throw new AssertionError("army did not turn on");
        });
        context.waitTicks(20);
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender();
            String[] me = new String[1];
            context.runOnClient(c -> me[0] = c.player.getName().getString());
            // "@p" botlardan birini tanlashi mumkin: ular ham o'yinchi
            cmd = line -> world.getServer().runCommand(line.replace("@p", me[0]));
            cmd.accept("gamemode survival @p");
            cmd.accept("difficulty peaceful");
            cmd.accept("forceload add -32 -32 47 47");
            cmd.accept("fill -30 100 -30 40 100 40 minecraft:stone");
            cmd.accept("tp @p 0.5 " + Y + " -8.5 0 0");
            context.waitTicks(20);
            army(true);
            submit("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":2}");
            context.waitTicks(60);

            phase("house", () -> {
                house();
                save("uy", 7, 9, 7);
                // Aynan kerakli material: ortib ham qolmasin, yetmay ham. Shisha keyin beriladi.
                Map<String, Integer> need = new LinkedHashMap<>();
                cells.values().forEach(s -> need.merge(s.replaceFirst("\\[.*", "").replace("wall_torch", "torch"), 1, Integer::sum));
                need.merge("minecraft:oak_slab", 1, Integer::sum);
                need.put("minecraft:oak_door", 1);
                need.put("minecraft:red_bed", 1);
                need.remove("minecraft:glass");
                cmd.accept("clear @p");
                need.forEach((item, n) -> cmd.accept("give @p " + item + " " + n));
                cmd.accept("fill 1 " + Y + " 1 2 " + (Y + 1) + " 2 minecraft:dirt"); // yo'lda turgan tuproq
                context.waitTicks(20);
                mission("uy", 0, 0, 2);
                int t = until(9000, () -> wrong(0, 0).size() < cells.size() / 2 + 60
                    && ArmyHub.debugUnits().stream().anyMatch(r -> r.contains("Material kutmoqda")));
                if (t < 0) throw new AssertionError("nobody waits for the missing glass");
                cmd.accept("give @p minecraft:glass 2");
                expectBuilt("house", 0, 0, 12000);
                expectClean(0, 0);
                context.takeScreenshot("40-blueprint-house");
                int[] left = new int[1];
                context.runOnClient(c -> left[0] = items());
                if (left[0] != 8) throw new AssertionError("items left " + left[0] + ", want the 8 dug dirt");
            });

            phase("cancelAndResume", () -> {
                tower();
                save("minora", 5, 13, 5);
                cmd.accept("clear @p");
                cmd.accept("give @p minecraft:bricks " + cells.size());
                mission("minora", 16, 0, 2);
                if (until(9000, () -> wrong(16, 0).size() < cells.size() / 2 && leftovers(16, 0) > 0) < 0) throw new AssertionError("no scaffold was used");
                for (int id = 1; id <= 4; id++) submit("{\"type\":\"cancel\",\"mission\":" + id + "}");
                expectClean(16, 0);
                int[] before = new int[1];
                context.runOnClient(c -> before[0] = wrong(16, 0).size());
                mission("minora", 16, 0, 2);
                expectBuilt("tower", 16, 0, 12000);
                expectClean(16, 0);
                context.takeScreenshot("41-blueprint-tower");
                int[] left = new int[1];
                context.runOnClient(c -> left[0] = items());
                System.out.println("VISUDO-PLAN tower was " + before[0] + " short when cancelled, items left " + left[0]);
                if (left[0] != 0) throw new AssertionError("items left " + left[0]);
            });

            phase("badFiles", () -> {
                for (String f : new String[] {"yoq", "../army", ""}) {
                    boolean refused = false;
                    try {
                        mission(f, 0, 0, 1);
                    } catch (AssertionError e) {
                        refused = true;
                    }
                    if (!refused) throw new AssertionError("accepted: " + f);
                }
            });

            submit("{\"type\":\"disband\",\"units\":\"all\"}");
            context.waitTicks(40);
            army(false);
        }
        String summary = String.join(" | ", results);
        System.out.println("VISUDO-PLAN SUMMARY " + summary);
        if (summary.contains("=FAIL")) throw new AssertionError(summary);
    }
}
