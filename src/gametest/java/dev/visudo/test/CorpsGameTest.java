package dev.visudo.test;

import com.google.gson.JsonParser;
import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.army.Blueprints;
import dev.visudo.client.army.SchematicFile;
import dev.visudo.client.gui.MenuScreen;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Notices;
import dev.visudo.core.Setting;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Armiyaning modullar bilan boshqarilishi: uyni saqlab, burib qurish; yetishmagan materialni topish; tansoqchilar; tanadan
 * tanaga o'tish; autopilot tugmalari. Hamma narsa menyudagi tugmalar orqali qilinadi, chat ishlatilmaydi.
 */
@SuppressWarnings("UnstableApiUsage")
public class CorpsGameTest implements FabricClientGameTest {
    private static final int Y = 101;

    private interface Body {
        void run() throws Exception;
    }

    private ClientGameTestContext context;
    private TestSingleplayerContext world;
    private Consumer<String> cmd;
    private final List<String> results = new ArrayList<>();

    private void phase(String name, Body body) {
        String only = System.getProperty("visudo.phase", "");
        if (!only.isEmpty() && !List.of(only.split("\\+")).contains(name)) return;
        try {
            body.run();
            results.add(name + "=ok");
        } catch (Throwable t) {
            results.add(name + "=FAIL(" + t.getMessage() + ")");
            System.out.println("VISUDO-CORPS " + name + " FAIL units=" + ArmyHub.debugUnits() + " notices=" + Notices.visible(12));
            context.takeScreenshot("fail-" + name);
        }
        System.out.println("VISUDO-CORPS " + results.get(results.size() - 1));
        context.runOnClient(c -> c.setScreen(null));
    }

    private static void expect(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private int until(int max, BooleanSupplier cond) {
        boolean[] ok = new boolean[1];
        for (int t = 0; t <= max; t += 10) {
            context.runOnClient(c -> ok[0] = cond.getAsBoolean());
            if (ok[0]) return t;
            if (t % 200 == 0 && t > 0) System.out.println("VISUDO-CORPS t=" + t + " " + ArmyHub.debugUnits());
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
            Setting<?> s = Modules.get(module).setting(setting);
            if (s == null || !s.parse(value)) throw new AssertionError(module + "." + setting + " does not take " + value);
        });
    }

    private void enable(String module, boolean on) {
        context.runOnClient(c -> {
            Module m = Modules.get(module);
            if (m.isEnabled() != on && !Modules.setEnabled(m, on)) throw new AssertionError(module + " did not switch");
        });
        context.waitTicks(5);
    }

    private void look(double x, double y, double z) {
        context.runOnClient(c -> c.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new net.minecraft.world.phys.Vec3(x, y, z)));
        context.waitTicks(2);
    }

    private void menu(String module, String shot) {
        context.runOnClient(c -> {
            MenuScreen.expandForTest(module);
            c.setScreen(new MenuScreen());
        });
        context.waitTicks(10);
        context.takeScreenshot(shot);
        context.runOnClient(c -> c.setScreen(null));
        context.waitTicks(2);
    }

    private static BlockState block(int x, int y, int z) {
        return Minecraft.getInstance().level.getBlockState(new BlockPos(x, y, z));
    }

    private static ServerPlayer me() {
        return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayer(Minecraft.getInstance().player.getUUID());
    }

    private static ServerPlayer bot(String name) {
        return Minecraft.getInstance().getSingleplayerServer().getPlayerList().getPlayerByName(name);
    }

    private static ServerLevel level() {
        return (ServerLevel) me().level();
    }

    private static int count(Player p, net.minecraft.world.item.Item i) {
        return p.getInventory().countItem(i);
    }

    private void disband() {
        context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString("{\"type\":\"disband\",\"units\":\"all\"}").getAsJsonObject()));
        context.waitTicks(40);
    }

    /** 5x5x4 uy: eshik, zina, sandiq (ichida 5 olmos), yozuvli tabela, hovuzcha. */
    private void sample(int x, int z) {
        cmd.accept(String.format("fill %d 101 %d %d 101 %d minecraft:stone_bricks", x, z, x + 4, z + 4));
        cmd.accept(String.format("fill %d 102 %d %d 103 %d minecraft:oak_planks hollow", x, z, x + 4, z + 4));
        cmd.accept(String.format("fill %d 102 %d %d 103 %d minecraft:air", x + 1, z + 1, x + 3, z + 3));
        cmd.accept(String.format("fill %d 104 %d %d 104 %d minecraft:stone_brick_slab", x, z, x + 4, z + 4));
        cmd.accept(String.format("setblock %d 102 %d minecraft:spruce_door[facing=north,half=lower]", x + 2, z + 4));
        cmd.accept(String.format("setblock %d 103 %d minecraft:spruce_door[facing=north,half=upper]", x + 2, z + 4));
        cmd.accept(String.format("setblock %d 102 %d minecraft:oak_stairs[facing=east]", x + 1, z + 1));
        cmd.accept(String.format("setblock %d 102 %d minecraft:chest[facing=south]{Items:[{Slot:4b,id:\"minecraft:diamond\",count:5}]}", x + 2, z + 1));
        cmd.accept(String.format("setblock %d 103 %d minecraft:oak_wall_sign[facing=south]{front_text:{messages:[\"Salom\",\"\",\"\",\"\"]}}", x + 3, z + 1));
        cmd.accept(String.format("setblock %d 101 %d minecraft:water", x + 1, z + 3));
    }

    @Override
    public void runTest(ClientGameTestContext ctx) {
        context = ctx;
        try (TestSingleplayerContext w = ctx.worldBuilder().create()) {
            world = w;
            w.getClientWorld().waitForChunksRender();
            String[] name = new String[1];
            ctx.runOnClient(c -> name[0] = c.player.getName().getString());
            cmd = line -> w.getServer().runCommand(line.replace("@p", name[0]));
            cmd.accept("gamerule spawn_mobs false");
            cmd.accept("time set 3000");
            cmd.accept("forceload add -64 -64 79 79");
            cmd.accept("fill -60 99 -60 -1 100 60 minecraft:stone");
            cmd.accept("fill 0 99 -60 60 100 60 minecraft:stone");
            cmd.accept("gamemode survival @p");
            cmd.accept("tp @p 0.5 101 0.5 0 0");
            ctx.waitTicks(40);

            phase("saveTurnBuild", this::saveTurnBuild);
            phase("gather", this::gather);
            phase("bodyguard", this::bodyguard);
            phase("swap", this::swap);
            phase("autopilot", this::autopilot);
            phase("farms", this::farms);
            phase("tower", this::tower);
            phase("skills", this::skills);
            phase("gear", this::gear);
            phase("travel", this::travel);
            phase("hills", this::hills);
            phase("load", this::load);
            phase("menus", () -> {
                menu("army", "56-menu-army");
                menu("autopilot", "57-menu-autopilot");
            });

            enable("army", false);
            ctx.waitTicks(20);
        }
        String summary = String.join(" | ", results);
        System.out.println("VISUDO-CORPS SUMMARY " + summary);
        if (summary.contains("=FAIL")) throw new AssertionError(summary);
    }

    private void saveTurnBuild() throws Exception {
        sample(-3, 8);
        cmd.accept("tp @p 0.5 102 17.5 180 10");
        context.waitTicks(20);
        look(-0.5, 103.5, 8.5 + 4);
        String name = SchematicFile.freeName("uy");
        press("build-saver", "uyni-o'zi-topsin");
        context.waitTicks(10);
        context.takeScreenshot("50-saver");
        press("build-saver", "saqlash");
        expect(until(100, () -> Files.exists(SchematicFile.path(name))) >= 0, "the house was not saved " + Notices.visible(5));
        int[] size = Blueprints.size(name + ".schem");
        expect(size != null && size[0] == 5 && size[1] == 4 && size[2] == 5, "wrong size " + java.util.Arrays.toString(size));
        enable("build-saver", false);

        cmd.accept("clear @p");
        cmd.accept("tp @p 14.5 101 4.5 0 25");
        cmd.accept("gamemode creative @p");
        context.waitTicks(20);
        set("blueprint", "chizma", name + ".schem");
        set("blueprint", "burish", "90");
        set("blueprint", "ishchilar", "2");
        look(14.5, 101, 12.5);
        press("blueprint", "shu-yerga-qo'yish");
        context.waitTicks(10);
        context.takeScreenshot("51-blueprint-preview");
        menu("blueprint", "52-menu-blueprint");
        press("blueprint", "qurish");
        // asl uyning (x, z) katagi 90 gradusda (4 - z, x) ga tushadi; markaz (14, 12), burchak (12, 10)
        List<String> wrong = new ArrayList<>();
        int t = until(6000, () -> {
            wrong.clear();
            for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) for (int y = 0; y < 4; y++) {
                BlockState want = block(-3 + x, Y + y, 8 + z).rotate(Rotation.CLOCKWISE_90), have = block(12 + 4 - z, Y + y, 10 + x);
                if (want != have) wrong.add(x + "," + y + "," + z + " " + want + " -> " + have);
            }
            return wrong.isEmpty();
        });
        context.takeScreenshot("53-turned-house");
        expect(t >= 0, wrong.size() + " wrong: " + wrong.stream().limit(5).toList());
        int[] diamonds = new int[1];
        String[] text = new String[1];
        context.waitTicks(20);
        world.getServer().runOnServer(c -> { // blok ichidagi ma'lumotni faqat server oqimidan o'qisa bo'ladi
            if (level().getBlockEntity(new BlockPos(12 + 4 - 1, Y + 1, 10 + 2)) instanceof ChestBlockEntity chest) diamonds[0] = chest.getItem(4).getCount();
            if (level().getBlockEntity(new BlockPos(12 + 4 - 1, Y + 2, 10 + 3)) instanceof SignBlockEntity sign) text[0] = sign.getFrontText().getMessage(0, false).getString();
        });
        System.out.println("VISUDO-CORPS turned house ticks=" + t + " diamonds=" + diamonds[0] + " sign=" + text[0]);
        expect(diamonds[0] == 5, "the chest holds " + diamonds[0] + " diamonds");
        expect("Salom".equals(text[0]), "the sign says " + text[0]);
        cmd.accept("gamemode survival @p");
        enable("blueprint", false);
        disband();
    }

    /** Qo'lda hech narsa yo'q: taxta, eshik, oyna, bruschatka zina uchun daraxt, qum va toshni ishchilar o'zi topadi. */
    private void gather() throws Exception {
        enable("army", true);
        cmd.accept("fill -40 101 -40 -12 112 -12 minecraft:air");
        cmd.accept("fill -40 98 -40 -12 100 -12 minecraft:dirt");
        cmd.accept("fill -40 100 -40 -12 100 -12 minecraft:grass_block");
        for (int[] at : new int[][] {{-36, -34}, {-30, -37}, {-24, -35}, {-17, -37}, {-37, -14}}) {
            cmd.accept(String.format("fill %d 104 %d %d 106 %d minecraft:oak_leaves", at[0] - 2, at[1] - 2, at[0] + 2, at[1] + 2));
            cmd.accept(String.format("fill %d 101 %d %d 105 %d minecraft:oak_log", at[0], at[1], at[0], at[1]));
        }
        cmd.accept("fill -39 100 -24 -34 100 -18 minecraft:sand");
        cmd.accept("fill -40 101 -30 -39 103 -26 minecraft:stone");
        // namuna: 4x4x4 kulba
        cmd.accept("fill 40 101 40 43 101 43 minecraft:cobblestone");
        cmd.accept("fill 40 102 40 43 103 43 minecraft:oak_planks");
        cmd.accept("fill 41 102 41 42 103 42 minecraft:air");
        cmd.accept("fill 40 104 40 43 104 43 minecraft:oak_slab");
        cmd.accept("setblock 41 102 43 minecraft:oak_door[facing=north,half=lower]");
        cmd.accept("setblock 41 103 43 minecraft:oak_door[facing=north,half=upper]");
        cmd.accept("setblock 40 103 41 minecraft:glass");
        cmd.accept("setblock 43 103 41 minecraft:glass");
        context.waitTicks(20);
        String name = SchematicFile.freeName("kulba");
        String[] err = new String[1];
        world.getServer().runOnServer(c -> {
            try {
                SchematicFile.save(level(), new BlockPos(40, 101, 40), new BlockPos(43, 104, 43), name);
            } catch (java.io.IOException e) {
                err[0] = e.getMessage();
            }
        });
        expect(err[0] == null, "not saved: " + err[0]);
        cmd.accept("clear @p");
        cmd.accept("tp @p -18.5 101 -16.5 90 20");
        context.waitTicks(20);
        set("army", "material-topish", "true");
        context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":3}").getAsJsonObject()));
        context.waitTicks(40);
        context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString("{\"type\":\"mission\",\"preset\":\"schematic\",\"file\":\"" + name
            + "\",\"at\":[-22,101,-24],\"workers\":3}").getAsJsonObject()));
        boolean[] seen = new boolean[1];
        int trip = until(1200, () -> ArmyHub.debugUnits().stream().anyMatch(r -> r.contains("Qidirmoqda")));
        expect(trip >= 0, "nobody went to look for blocks");
        context.waitTicks(100);
        context.takeScreenshot("54-gathering");
        List<String> wrong = new ArrayList<>();
        int t = until(8000, () -> {
            wrong.clear();
            for (BlockPos p : BlockPos.betweenClosed(40, 101, 40, 43, 104, 43)) {
                BlockState want = block(p.getX(), p.getY(), p.getZ()), have = block(p.getX() - 62, p.getY(), p.getZ() - 64);
                if (!have.is(want.getBlock())) wrong.add(p.toShortString() + " " + want.getBlock() + " -> " + have.getBlock());
            }
            return wrong.isEmpty();
        });
        System.out.println("VISUDO-CORPS gather ticks=" + t + " wrong=" + wrong.size());
        look(-20, 102, -22);
        context.takeScreenshot("55-gathered-hut");
        expect(t >= 0, wrong.size() + " wrong: " + wrong.stream().limit(5).toList());
        disband();
    }

    private void bodyguard() {
        cmd.accept("difficulty hard");
        cmd.accept("tp @p 20.5 101 -20.5 0 10");
        cmd.accept("effect give @p minecraft:instant_health 1 4");
        context.waitTicks(20);
        set("bodyguard", "askarlar", "3");
        set("bodyguard", "o'qchilar", "2");
        set("army", "aslaha", "iron");
        enable("bodyguard", true);
        int t = until(600, () -> ArmyHub.debugUnits().stream().filter(r -> r.contains(",protect,")).count() == 5);
        expect(t >= 0, "the squad is not complete");
        context.waitTicks(60);
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            cmd.accept(String.format(java.util.Locale.ROOT, "summon minecraft:%s %.1f 101 %.1f {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"}}}",
                i % 4 == 3 ? "skeleton" : i % 4 == 2 ? "creeper" : "zombie", 20.5 + Math.cos(a) * 13, -20.5 + Math.sin(a) * 13));
        }
        context.waitTicks(60);
        context.takeScreenshot("58-bodyguards");
        int[] mobs = new int[1];
        int won = until(1500, () -> {
            mobs[0] = level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, me().getBoundingBox().inflate(40)).size();
            return mobs[0] == 0;
        });
        float[] hp = new float[1];
        context.runOnClient(c -> hp[0] = me().getHealth());
        System.out.println("VISUDO-CORPS bodyguard won=" + won + " mobs=" + mobs[0] + " my hp=" + hp[0] + " " + ArmyView.units());
        expect(won >= 0, mobs[0] + " monsters are still alive");
        expect(hp[0] > 8, "the owner was left with " + hp[0]);
        // halok bo'lgan askar o'rniga yangisi keladi
        String victim = ArmyView.units().stream().filter(u -> u.role().equals("soldier")).findFirst().orElseThrow().name();
        cmd.accept("kill " + victim);
        int back = until(900, () -> ArmyHub.debugUnits().stream().filter(r -> r.contains(",protect,") && r.contains(",soldier,")).count() == 3
            && ArmyView.units().stream().noneMatch(u -> u.name().equals(victim)));
        expect(back >= 0, "no replacement came");
        enable("bodyguard", false);
        context.waitTicks(20);
        disband();
        cmd.accept("difficulty peaceful");
    }

    private void swap() {
        enable("army", true);
        cmd.accept("clear @p");
        cmd.accept("give @p minecraft:diamond 7");
        cmd.accept("tp @p -20.5 101 20.5 0 0");
        context.waitTicks(10);
        set("army", "soni", "2");
        set("army", "aslaha", "basic");
        press("army", "askar-yaratish");
        context.waitTicks(40);
        String[] bot = new String[1];
        context.runOnClient(c -> bot[0] = ArmyView.units().get(0).name());
        cmd.accept("tp " + bot[0] + " -20.5 101 45.5");
        context.waitTicks(20);
        context.runOnClient(c -> Modules.get("body-swap").setting("bot").parse(ArmyView.units().get(0).shown()));
        enable("body-swap", true);
        expect(until(100, () -> count(Minecraft.getInstance().player, Items.STONE_SWORD) == 1) >= 0, "the bot's sword did not come to me");
        context.waitTicks(20);
        context.takeScreenshot("59-in-bot-body");
        context.runOnClient(c -> {
            expect(c.player.getZ() > 32, "I am at z=" + c.player.getZ()); // bot joyiga qaytayotgan edi
            expect(count(c.player, Items.DIAMOND) == 0, "I still hold my diamonds");
            expect(count(bot(bot[0]), Items.DIAMOND) == 7, "the keeper holds " + count(bot(bot[0]), Items.DIAMOND) + " diamonds");
            expect(Math.abs(bot(bot[0]).getZ() - 20.5) < 3, "the keeper stands at z=" + bot(bot[0]).getZ());
        });
        // keyingi botga sakrash: birinchi bot o'z narsalari bilan qoladi, mening narsalarim ikkinchisida
        press("body-swap", "keyingi-bot");
        context.waitTicks(20);
        context.runOnClient(c -> {
            expect(count(bot(bot[0]), Items.STONE_SWORD) == 1, "the first bot lost its sword");
            expect(count(bot(ArmyView.units().get(1).name()), Items.DIAMOND) == 7, "the second bot does not keep my diamonds");
        });
        press("body-swap", "o'z-tanamga-qaytish");
        expect(until(100, () -> count(Minecraft.getInstance().player, Items.DIAMOND) == 7) >= 0, "my diamonds did not come back");
        context.waitTicks(10);
        context.runOnClient(c -> expect(Math.abs(c.player.getZ() - 20.5) < 3, "I came back to z=" + c.player.getZ()));

        // bot tanasida halok bo'lish: qayta tug'ilganda o'z tanam va narsalarim, bot esa yo'q
        enable("body-swap", true);
        context.waitTicks(20);
        cmd.accept("kill @p");
        context.waitTicks(30);
        context.runOnClient(c -> c.player.respawn());
        int t = until(200, () -> Minecraft.getInstance().player.isAlive() && count(Minecraft.getInstance().player, Items.DIAMOND) == 7);
        expect(t >= 0, "after dying in the bot's body my things are gone");
        expect(until(200, () -> ArmyView.units().size() == 1) >= 0, "the dead bot is still in the army");
        enable("body-swap", false);

        // armiya o'chirilsa ham o'z tanamga qaytaman
        enable("body-swap", true);
        context.waitTicks(20);
        enable("army", false);
        context.waitTicks(20);
        context.runOnClient(c -> expect(count(c.player, Items.DIAMOND) == 7, "switching the army off left me without my things"));
        enable("body-swap", false);
        enable("army", true);
        context.waitTicks(20);
        disband();
    }

    private int inChest(BlockPos p, net.minecraft.world.item.Item... items) {
        int[] n = new int[1];
        world.getServer().runOnServer(c -> {
            if (level().getBlockEntity(p) instanceof ChestBlockEntity chest) for (var i : items) n[0] += chest.countItem(i);
        });
        return n[0];
    }

    /** Tayyor fermalarni botlar quradi va fermalar haqiqatan hosil beradi. */
    private void farms() {
        cmd.accept("gamemode creative @p");
        cmd.accept("fill 20 101 20 58 110 58 minecraft:air");
        cmd.accept("tp @p 38.5 101 26.5 0 20");
        cmd.accept("gamerule random_tick_speed 0");
        context.waitTicks(20);
        enable("army", true);
        set("army", "aslaha", "basic");
        context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":4}").getAsJsonObject()));
        context.waitTicks(40);
        for (String m : new String[] {"\"ferma-shakarqamish\",\"at\":[24,101,34]", "\"ferma-dala\",\"at\":[40,101,34]"}) {
            context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString("{\"type\":\"mission\",\"preset\":\"schematic\",\"file\":" + m + ",\"workers\":2}").getAsJsonObject()));
        }
        int t = until(6000, () -> {
            var ms = ArmyView.missions();
            return ms.size() >= 2 && ms.get(ms.size() - 1).getAsJsonObject().get("status").getAsString().equals("done")
                && ms.get(ms.size() - 2).getAsJsonObject().get("status").getAsString().equals("done");
        });
        System.out.println("VISUDO-CORPS farms built=" + t + " " + Notices.visible(6));
        expect(t >= 0, "the farms were not built: " + ArmyView.missions());
        context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString("{\"type\":\"order\",\"kind\":\"farm\",\"units\":\"all\",\"at\":[45,102,39],\"radius\":8}").getAsJsonObject()));
        // o'sishni butun dunyoda emas, faqat fermalarda tezlashtiramiz
        for (int i = 0; i < 90; i++) {
            context.waitTicks(10);
            int at = i;
            world.getServer().runOnServer(c -> {
                if (at % 20 == 0) {
                    StringBuilder b = new StringBuilder();
                    for (int z = 36; z < 39; z++) for (int x = 24; x < 35; x++) b.append(brief(level().getBlockState(new BlockPos(x, z == 36 ? 103 : 102, z)))).append(x == 34 ? " / " : " ");
                    System.out.println("VISUDO-CORPS cane " + at + ": " + b);
                }
                for (BlockPos p : BlockPos.betweenClosed(24, 102, 34, 51, 106, 46)) {
                    for (int k = 0; k < 12; k++) {
                        BlockState st = level().getBlockState(p);
                        if (st.is(Blocks.SUGAR_CANE) || st.getBlock() instanceof net.minecraft.world.level.block.CropBlock) st.randomTick(level(), p, level().getRandom());
                    }
                }
            });
        }
        cmd.accept("tp @p 38.5 108 28.5 0 45");
        context.waitTicks(10);
        context.takeScreenshot("60-farms");
        world.getServer().runOnServer(c -> {
            StringBuilder b = new StringBuilder();
            for (int x = 24; x < 34; x += 3) for (int y = 101; y < 106; y++) for (int z = 34; z < 38; z++) {
                b.append(level().getBlockState(new BlockPos(x, y, z)).toString().replace("Block{minecraft:", "").replace("}", "")).append(z == 37 ? "\n" : " | ");
            }
            System.out.println("VISUDO-CORPS cane farm\n" + b);
        });
        int cane = inChest(new BlockPos(24 + 10, 101, 34 + 3), Items.SUGAR_CANE);
        int food = inChest(new BlockPos(40 + 7, 102, 34 + 11), Items.WHEAT, Items.CARROT, Items.POTATO);
        System.out.println("VISUDO-CORPS farms cane=" + cane + " food=" + food + " " + ArmyHub.debugUnits());
        cmd.accept("gamerule random_tick_speed 3");
        expect(cane >= 8, "only " + cane + " sugar cane reached the chest");
        expect(food >= 20, "only " + food + " crops reached the chest");
        disband();
    }

    /** Baliq ovi, mashq jangi va noldan olmosgacha jihozlanish (rudalar yaqinga qo'yilgan). */
    private void skills() {
        enable("army", true);
        cmd.accept("gamemode survival @p");
        cmd.accept("clear @p");
        cmd.accept("fill 20 101 -58 58 112 -28 minecraft:air");
        cmd.accept("fill 40 99 -56 48 100 -48 minecraft:water");
        cmd.accept("setblock 44 101 -46 minecraft:chest");
        cmd.accept("tp @p 44.5 101 -44.5 180 20");
        context.waitTicks(20);
        order("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":3}");
        context.waitTicks(40);
        order("{\"type\":\"order\",\"kind\":\"fish\",\"units\":\"all\",\"at\":[44,101,-47]}");
        context.waitTicks(200);
        context.takeScreenshot("62-fishing");
        int[] caught = new int[1];
        for (int i = 0; i < 24 && caught[0] < 2; i++) {
            context.waitTicks(100);
            world.getServer().runOnServer(c -> caught[0] = level().getBlockEntity(new BlockPos(44, 101, -46)) instanceof ChestBlockEntity chest
                ? java.util.stream.IntStream.range(0, 27).map(k -> chest.getItem(k).getCount()).sum() : -1);
        }
        System.out.println("VISUDO-CORPS fishing: chest holds " + caught[0]);
        expect(caught[0] >= 2, "the chest holds " + caught[0] + " catches");
        disband();

        order("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":1}");
        context.waitTicks(40);
        order("{\"type\":\"order\",\"kind\":\"spar\",\"units\":\"all\"}");
        boolean[] hurt = new boolean[1];
        int t = until(1200, () -> {
            hurt[0] |= me().getHealth() < 20;
            return Notices.visible(6).stream().anyMatch(l -> l.text().contains("yutdi"));
        });
        context.runOnClient(c -> expect(me().isAlive() && me().getHealth() == 20, "I was not healed after sparring"));
        expect(t >= 0 && hurt[0], "sparring did not end, hurt=" + hurt[0]);
        disband();

    }

    /** Noldan olmosgacha jihozlanish: rudalar va daraxtlar yaqinga qo'yilgan. */
    private void gear() {
        enable("army", true);
        cmd.accept("gamemode survival @p");
        cmd.accept("fill 20 101 -58 58 112 -28 minecraft:air");
        cmd.accept("tp @p 44.5 101 -30.5 180 20");
        for (int[] at : new int[][] {{22, -56}, {28, -56}, {34, -56}, {22, -50}, {28, -50}, {34, -50}, {52, -42}, {52, -36}, {46, -36}}) {
            cmd.accept(String.format("fill %d 104 %d %d 106 %d minecraft:oak_leaves", at[0] - 2, at[1] - 2, at[0] + 2, at[1] + 2));
            cmd.accept(String.format("fill %d 101 %d %d 105 %d minecraft:oak_log", at[0], at[1], at[0], at[1]));
        }
        cmd.accept("fill 22 101 -40 26 102 -34 minecraft:stone");
        cmd.accept("fill 30 101 -40 34 102 -34 minecraft:iron_ore");
        cmd.accept("fill 38 101 -40 42 102 -34 minecraft:diamond_ore");
        order("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":1,\"survive\":true}");
        context.waitTicks(40);
        order("{\"type\":\"order\",\"kind\":\"gear\",\"units\":\"all\"}");
        String[] wears = {""};
        int t = until(9000, () -> {
            wears[0] = "";
            for (var u : ArmyView.units()) {
                ServerPlayer b = bot(u.name());
                if (b != null) for (var slot : new net.minecraft.world.entity.EquipmentSlot[] {net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
                    net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.OFFHAND}) wears[0] += b.getItemBySlot(slot).getItem() + " ";
            }
            return wears[0].contains("diamond_helmet") && wears[0].contains("diamond_boots") && wears[0].contains("diamond_chestplate") && wears[0].contains("diamond_leggings") && wears[0].contains("shield");
        });
        System.out.println("VISUDO-CORPS gear: from nothing to diamond in " + t + " ticks, wears " + wears[0]);
        context.takeScreenshot("63-gear");
        expect(t >= 0, "wears " + wears[0]);
        disband();
    }

    private static String brief(BlockState st) {
        return st.toString().replaceAll(".*minecraft:(\\w+)}", "$1").replaceAll("facing.*", "");
    }

    /** Narvon bilan minora ustiga, chuqur kanaldan suzib va elitrada uzoqqa. */
    private void travel() {
        enable("army", true);
        set("army", "aslaha", "netherite");
        cmd.accept("gamemode creative @p");
        cmd.accept("fill -60 101 -60 60 101 -30 minecraft:air");
        cmd.accept("tp @p -50.5 101 -50.5 -90 0");
        // 7 blok balandlikdagi maydoncha, unga faqat narvon bilan chiqiladi
        cmd.accept("fill -46 101 -56 -42 107 -52 minecraft:stone_bricks");
        cmd.accept("fill -47 101 -54 -47 107 -54 minecraft:ladder[facing=west]");
        order("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":1}");
        context.waitTicks(40);
        order("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[-44,108,-54]}");
        int up = until(600, () -> bots().allMatch(b -> b.getY() > 107.9 && b.getX() > -46));
        System.out.println("VISUDO-CORPS travel ladder up " + up);
        context.takeScreenshot("64-ladder");
        order("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[-52,101,-46]}");
        int down = until(600, () -> bots().allMatch(b -> b.getY() < 101.1 && b.getX() < -50));
        System.out.println("VISUDO-CORPS travel ladder down " + down);
        // chetdan chetgacha chuqur kanal
        cmd.accept("fill -40 96 -60 -34 100 60 minecraft:stone");
        cmd.accept("fill -39 97 -60 -35 100 60 minecraft:water");
        order("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[-28,101,-46]}");
        int swim = until(600, () -> bots().allMatch(b -> b.getX() > -30));
        System.out.println("VISUDO-CORPS travel swim " + swim);
        cmd.accept("fill -40 99 -60 -34 100 60 minecraft:stone");
        // 100 blok: o'rtada baland devor, elitra ustidan o'tadi
        cmd.accept("fill 10 101 -60 11 116 60 minecraft:stone_bricks");
        cmd.accept("tp @p -20.5 101 -40.5 -90 -15");
        order("{\"type\":\"order\",\"kind\":\"move\",\"units\":\"all\",\"at\":[54,101,40]}");
        boolean[] flew = new boolean[1];
        flew[0] = until(200, () -> bots().anyMatch(net.minecraft.world.entity.LivingEntity::isFallFlying)) >= 0;
        context.waitTicks(25);
        String name = context.computeOnClient(c -> ArmyView.units().iterator().next().name());
        cmd.accept("execute at " + name + " run tp @p ~-5 ~-1 ~-3 facing entity " + name);
        context.waitTicks(2);
        context.takeScreenshot("65-elytra");
        int far = until(900, () -> {
            boolean now = bots().anyMatch(net.minecraft.world.entity.LivingEntity::isFallFlying);
            flew[0] |= now;
            return bots().allMatch(b -> Math.hypot(b.getX() - 54, b.getZ() - 40) < 3 && b.getY() < 102);
        });
        context.waitTicks(20);
        String chest = context.computeOnClient(c -> bots().map(b -> b.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).getItem() + " hp " + b.getHealth()).toList().toString());
        System.out.println("VISUDO-CORPS travel flight " + far + " flew " + flew[0] + " wears " + chest);
        cmd.accept("fill 10 101 -60 11 116 60 minecraft:air");
        disband();
        set("army", "aslaha", "basic");
        expect(up >= 0 && down >= 0, "ladder up " + up + " down " + down);
        expect(swim >= 0, "did not cross the canal");
        expect(far >= 0 && flew[0] && chest.contains("chestplate"), "flight " + far + " flew " + flew[0] + " " + chest);
    }

    private static java.util.stream.Stream<ServerPlayer> bots() {
        return ArmyView.units().stream().map(u -> bot(u.name())).filter(java.util.Objects::nonNull);
    }

    /** Notekis yer: bir tomoni tepalik, bir tomoni chuqur; uy /army schematic bilan buyuriladi. */
    private void hills() throws Exception {
        enable("army", true);
        cmd.accept("gamemode creative @p");
        cmd.accept("fill -60 97 0 -20 112 40 minecraft:air");
        cmd.accept("fill -60 97 0 -20 98 40 minecraft:dirt");
        cmd.accept("fill -60 99 0 -41 100 40 minecraft:dirt");
        cmd.accept("fill -60 101 0 -44 102 40 minecraft:grass_block");
        cmd.accept("fill -60 103 0 -47 103 14 minecraft:grass_block");
        cmd.accept("fill 40 101 40 48 104 46 minecraft:cobblestone");
        cmd.accept("fill 41 102 41 47 103 45 minecraft:air");
        cmd.accept("setblock 44 102 46 minecraft:oak_door[facing=north,half=lower]");
        cmd.accept("setblock 44 103 46 minecraft:oak_door[facing=north,half=upper]");
        context.waitTicks(20);
        String name = SchematicFile.freeName("tepalik");
        world.getServer().runOnServer(c -> {
            try {
                SchematicFile.save(level(), new BlockPos(40, 101, 40), new BlockPos(48, 104, 46), name);
            } catch (java.io.IOException e) {
                System.out.println("VISUDO-CORPS hills not saved " + e);
            }
        });
        cmd.accept("fill 40 101 40 48 104 46 minecraft:air");
        cmd.accept("tp @p -42.5 101 22.5 180 25");
        order("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":3}");
        context.waitTicks(40);
        order("{\"type\":\"mission\",\"preset\":\"schematic\",\"file\":\"" + name + "\",\"at\":[-47,101,8],\"workers\":3}");
        context.waitTicks(20); // eski missiyaning "tayyor" holati o'rniga yangisi chiqsin
        int t = until(3000, () -> {
            var ms = ArmyView.missions();
            return !ms.isEmpty() && ms.get(ms.size() - 1).getAsJsonObject().get("status").getAsString().equals("done");
        });
        context.waitTicks(10);
        context.takeScreenshot("66-hills");
        int[] bad = new int[2];
        world.getServer().runOnServer(c -> {
            for (int x = -47; x <= -39; x++) for (int z = 8; z <= 14; z++) {
                for (int y = 97; y <= 100; y++) if (!level().getBlockState(new BlockPos(x, y, z)).is(net.minecraft.tags.BlockTags.DIRT)) bad[0]++;
                if (!level().getBlockState(new BlockPos(x, 101, z)).is(Blocks.COBBLESTONE)) bad[1]++;
                boolean wall = x == -47 || x == -39 || z == 8 || z == 14;
                if (!wall && !level().getBlockState(new BlockPos(x, 102, z)).isAir()) bad[1]++;
            }
        });
        System.out.println("VISUDO-CORPS hills built in " + t + ", base holes " + bad[0] + ", wrong " + bad[1] + " " + Notices.visible(3));
        disband();
        expect(t >= 0 && bad[0] == 0 && bad[1] == 0, "built " + t + " holes " + bad[0] + " wrong " + bad[1]);
    }

    /** 24 bot serverga qancha yuk beradi: bo'sh turganda, egasi ortidan yurganda va material yig'ayotganda. */
    private void load() {
        enable("army", true);
        cmd.accept("gamemode creative @p");
        cmd.accept("tp @p 0.5 101 0.5 0 0");
        double[] ms = {0, load(null, null), 0, 0};
        order("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":12}");
        order("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":12}");
        context.waitTicks(60);
        ms[2] = load(null, null);
        ms[3] = load("{\"type\":\"order\",\"kind\":\"follow\",\"units\":\"all\"}", "tp @p 40.5 101 -40.5 0 0");
        double work = load("{\"type\":\"order\",\"kind\":\"gear\",\"units\":\"role:worker\"}", null);
        System.out.println("VISUDO-CORPS load, ms per tick: no bots " + ms[1] + ", 24 idle " + ms[2] + ", 24 following " + ms[3] + ", 12 gathering " + work);
        expect(ArmyView.units().size() == 24, "only " + ArmyView.units().size() + " bots");
        expect(Math.max(ms[2], Math.max(ms[3], work)) < 50, "the server cannot keep 20 ticks a second");
        disband();
    }

    /** So'nggi 100 tickning o'rtacha vaqti. */
    private double load(String order, String line) {
        if (order != null) order(order);
        if (line != null) cmd.accept(line);
        context.waitTicks(110);
        return world.getServer().computeOnServer(s -> Math.round(s.getAverageTickTimeNanos() / 10000.0) / 100.0);
    }

    private void order(String json) {
        context.runOnClient(c -> ArmyHub.submit(JsonParser.parseString(json).getAsJsonObject()));
        context.waitTicks(2);
    }

    /** Tajriba fermasi: chizma to'g'ridan-to'g'ri qo'yiladi (qurish alohida sinalgan) va moblar pastga yig'iladi. */
    private void tower() {
        cmd.accept("gamemode creative @p");
        cmd.accept("tp @p -20.5 101 -50.5 0 0");
        cmd.accept("forceload add -60 0 -16 60");
        context.waitTicks(20);
        int ox = -50, oz = 20;
        Blueprints.list(); // tayyor fermalarni papkaga yozadi
        String[] err = new String[1];
        world.getServer().runOnServer(srv -> {
            try (var in = Files.newInputStream(Blueprints.dir().resolve("ferma-tajriba.schem"))) {
                var sch = dev.visudo.core.Schematic.read(in);
                for (int pass = 0; pass < 2; pass++) for (var b : sch.buildOrder()) {
                    if (dev.visudo.army.Blueprint.wet(b.state()) != (pass == 1)) continue;
                    BlockState st = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK, b.state(), false).blockState();
                    level().setBlock(new BlockPos(ox + b.x(), Y + b.y(), oz + b.z()), st, pass == 1 ? 3 : 18);
                }
            } catch (Exception e) {
                err[0] = String.valueOf(e);
            }
        });
        expect(err[0] == null, "not placed: " + err[0]);
        cmd.accept("difficulty hard");
        cmd.accept("gamerule spawn_mobs true");
        cmd.accept("gamerule spawn_monsters false");
        cmd.accept("gamerule spawn_monsters true"); // sinov dunyosi monstrsiz ochiladi, qoida qayta o'qiladi
        int[] n = new int[3];
        // o'yinchi uzoqda, tushgan moblar o'z-o'zidan yo'qolib turadi: shuning uchun tushgan turli moblar sanaladi
        java.util.Set<java.util.UUID> down = new java.util.HashSet<>(), weak = new java.util.HashSet<>();
        for (int i = 0; i < 160 && n[0] < 8; i++) {
            // maydoncha tagidagi qorong'i bo'shliqda paydo bo'lgan moblar limitni to'ldirib qo'ymasin
            if (i % 40 > 20) cmd.accept("kill @e[type=!player,x=-300,y=-64,z=-300,dx=600,dy=155,dz=600]");
            context.waitTicks(15);
            int k = i;
            world.getServer().runOnServer(srv -> {
                n[2] = 0;
                int all = level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, new net.minecraft.world.phys.AABB(-300, -64, -300, 300, 300, 300)).size();
                if (k % 20 == 0) System.out.println("VISUDO-CORPS tower " + k + ": monsters " + all + " light " + level().getRawBrightness(new BlockPos(ox + 4, Y + 24, oz + 4), 0) + " sim " + srv.getPlayerList().getSimulationDistance() + " peaceful " + level().getDifficulty() + " spawn " + level().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS) + " mobs " + level().getChunkSource().getLastSpawnState() .getMobCategoryCounts() + "/" + level().getChunkSource().getLastSpawnState().getSpawnableChunkCount() + " near " + level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(-300, -64, -300, 300, 300, 300)).size() + " floor " + level().getBlockState(new BlockPos(ox + 4, Y + 23, oz + 4)));
                var box = new net.minecraft.world.phys.AABB(ox, Y - 1, oz, ox + 20, Y + 30, oz + 20);
                for (var m : level().getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class, box)) {
                    n[2]++;
                    if (m.getY() > Y + 3 || !m.onGround() || Math.abs(m.getX() - (ox + 10)) > 1.2 || Math.abs(m.getZ() - (oz + 10)) > 1.2) continue;
                    down.add(m.getUUID());
                    if (m.getHealth() <= 6) weak.add(m.getUUID());
                    if (k % 5 == 0) System.out.println("VISUDO-CORPS tower mob " + m.getType().toShortString() + " hp " + m.getHealth() + " at " + m.position() + " in " + level().getBlockState(m.blockPosition()));
                }
                n[0] = down.size();
                n[1] = weak.size();
            });
        }
        System.out.println("VISUDO-CORPS tower: at the bottom " + n[0] + ", weak " + n[1] + ", in the farm " + n[2]);
        cmd.accept("tp @p -40.5 101 44.5 180 5");
        context.waitTicks(20);
        context.takeScreenshot("61-tower");
        cmd.accept("gamerule spawn_mobs false");
        cmd.accept("difficulty peaceful");
        expect(n[0] >= 4, "only " + n[0] + " mobs came down, " + n[2] + " are in the farm");
        expect(n[1] * 2 >= n[0], "only " + n[1] + " of " + n[0] + " are nearly dead");
    }

    private void autopilot() {
        cmd.accept("tp @p 30.5 101 0.5 0 0");
        cmd.accept("fill 26 101 8 36 103 8 minecraft:stone");
        context.waitTicks(20);
        press("autopilot", "shu-joyni-saqlash");
        String[] saved = new String[1];
        context.runOnClient(c -> saved[0] = dev.visudo.core.Waypoints.shared().all().get(dev.visudo.core.Waypoints.shared().size() - 1).name());
        cmd.accept("tp @p 30.5 101 20.5 180 0");
        context.waitTicks(20);
        set("autopilot", "manzil", "saqlangan joy");
        set("autopilot", "saqlangan-joy", saved[0]);
        press("autopilot", "yurish");
        int t = until(600, () -> Math.hypot(Minecraft.getInstance().player.getX() - 30.5, Minecraft.getInstance().player.getZ() - 0.5) < 1.5);
        System.out.println("VISUDO-CORPS autopilot home=" + t);
        expect(t >= 0, "did not walk around the wall to the saved place");
        context.waitTicks(20);
        cmd.accept("summon minecraft:cow 30.5 101 -20.5 {NoAI:1b,CustomName:\"Ola\"}");
        context.waitTicks(20);
        set("autopilot", "kimga-ergashish", "Ola");
        press("autopilot", "ergashish");
        t = until(400, () -> Math.abs(Minecraft.getInstance().player.getZ() + 20.5) < 4);
        expect(t >= 0, "did not reach the cow");
        cmd.accept("tp @e[type=minecraft:cow] 42.5 101 -20.5");
        t = until(400, () -> Math.abs(Minecraft.getInstance().player.getX() - 42.5) < 4);
        expect(t >= 0, "did not follow the cow");
        enable("autopilot", false);
        cmd.accept("kill @e[type=minecraft:cow]");
    }
}
