package dev.visudo.test;

import dev.visudo.client.modules.AutoBuilderModule;
import dev.visudo.client.modules.CollapseMapModule;
import dev.visudo.client.modules.PearlEscapeModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.schem.Schematic;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;

/** auto-builder, collapse-map and pearl-escape against the real game. */
@SuppressWarnings("UnstableApiUsage")
final class VisudoRoadmapSecond {
    private static final int X = 7000, Y = 120, Z = 7000;

    private VisudoRoadmapSecond() {
    }

    static void run(ClientGameTestContext context, Consumer<String> server) {
        // the portal test ends in the Nether
        server.accept("execute as @a in minecraft:overworld run tp @s " + (X + 0.5) + " " + (Y + 2) + " " + (Z + 0.5));
        context.waitFor(client -> client.level != null && client.level.dimension() == Level.OVERWORLD, 400);
        server.accept("gamemode survival @a");
        server.accept("difficulty easy");
        server.accept("gamerule spawn_mobs false");
        server.accept("time set noon");
        server.accept("forceload add " + (X - 48) + " " + (Z - 48) + " " + (X + 48) + " " + (Z + 48));
        server.accept("fill " + (X - 30) + " " + (Y - 1) + " " + (Z - 30) + " " + (X + 30) + " " + (Y - 1) + " " + (Z + 30) + " minecraft:stone");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 30");
        server.accept("clear @a");
        context.waitTicks(100);
        build(context, server);
        collapse(context, server);
        pearl(context, server);
    }

    private static Module module(String name) {
        Module m = Modules.get(name);
        if (m == null) throw new AssertionError("module is not registered: " + name);
        return m;
    }

    private static void build(ClientGameTestContext context, Consumer<String> server) {
        List<Schematic.Cell> cells = new ArrayList<>();
        for (int x = 0; x < 3; x++) cells.add(new Schematic.Cell(x, 0, 0, "minecraft:cobblestone"));
        cells.add(new Schematic.Cell(0, 1, 0, "minecraft:oak_log[axis=y]"));
        cells.add(new Schematic.Cell(1, 1, 0, "minecraft:oak_log[axis=x]"));
        cells.add(new Schematic.Cell(2, 1, 0, "minecraft:stone_slab[type=top]"));
        cells.add(new Schematic.Cell(0, 2, 0, "minecraft:oak_stairs[facing=east,half=bottom]"));
        cells.add(new Schematic.Cell(1, 2, 0, "minecraft:stone_slab[type=bottom]"));
        cells.add(new Schematic.Cell(2, 0, 1, "minecraft:sand"));
        cells.add(new Schematic.Cell(0, 2, 1, "minecraft:cobblestone")); // floats: needs a temporary support
        cells.add(new Schematic.Cell(1, 0, 1, "minecraft:piston[facing=up]")); // not supported
        server.accept("item replace entity @a hotbar.0 with minecraft:cobblestone 16");
        server.accept("item replace entity @a hotbar.1 with minecraft:oak_log 4");
        server.accept("item replace entity @a hotbar.2 with minecraft:stone_slab 4");
        server.accept("item replace entity @a hotbar.3 with minecraft:oak_stairs 2");
        server.accept("item replace entity @a inventory.0 with minecraft:sand 2"); // in the bag: has to be fetched
        server.accept("item replace entity @a hotbar.4 with minecraft:dirt 8");
        context.waitTicks(20);
        BlockPos origin = new BlockPos(X - 1, Y, Z + 2);
        context.runOnClient(client -> {
            if (!((AutoBuilderModule) module("auto-builder")).start(new Schematic(cells), origin)) throw new AssertionError("builder did not start");
        });
        context.waitTicks(8);
        context.takeScreenshot("43-auto-builder");
        context.waitFor(client -> !module("auto-builder").isEnabled(), 600);
        context.takeScreenshot("44-auto-builder-done");
        context.runOnClient(client -> {
            AutoBuilderModule b = (AutoBuilderModule) module("auto-builder");
            System.out.println("VISUDO-ROAD build done=" + b.done() + "/" + b.total() + " skipped=" + b.skipped());
            if (!b.finished() || b.skipped() != 1) throw new AssertionError("builder stopped early: " + b.done() + "/" + b.total());
            for (Schematic.Cell c : cells) {
                var s = client.level.getBlockState(origin.offset(c.x(), c.y(), c.z()));
                if (c.state().contains("piston")) continue;
                String name = c.state().substring(0, c.state().indexOf('[') < 0 ? c.state().length() : c.state().indexOf('['));
                boolean ok = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals(name);
                if (ok && s.getBlock() instanceof SlabBlock) ok = c.state().contains("type=" + s.getValue(SlabBlock.TYPE).getSerializedName());
                if (ok && s.getBlock() instanceof StairBlock) ok = c.state().contains("facing=" + s.getValue(StairBlock.FACING).getSerializedName());
                if (ok && s.getBlock() instanceof RotatedPillarBlock) ok = c.state().contains("axis=" + s.getValue(RotatedPillarBlock.AXIS).getSerializedName());
                if (!ok) throw new AssertionError("wrong block for " + c + ": " + s);
            }
            for (int y = 0; y < 2; y++) {
                if (!client.level.getBlockState(origin.offset(0, y, 1)).isAir()) throw new AssertionError("the temporary support was left at height " + y);
            }
        });
        server.accept("fill " + (X - 4) + " " + Y + " " + (Z - 4) + " " + (X + 4) + " " + (Y + 4) + " " + (Z + 4) + " minecraft:air");
        server.accept("clear @a");
    }

    private static void collapse(ClientGameTestContext context, Consumer<String> server) {
        BlockPos base = new BlockPos(X, Y, Z + 3);
        server.accept("setblock " + X + " " + Y + " " + (Z + 3) + " minecraft:cobblestone");
        server.accept("fill " + X + " " + (Y + 1) + " " + (Z + 3) + " " + X + " " + (Y + 4) + " " + (Z + 3) + " minecraft:sand");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 20");
        context.waitTicks(20);
        context.runOnClient(client -> Modules.setEnabled(module("collapse-map"), true));
        context.waitTicks(30);
        context.takeScreenshot("45-collapse-map");
        context.runOnClient(client -> {
            CollapseMapModule c = (CollapseMapModule) module("collapse-map");
            System.out.println("VISUDO-ROAD collapse weakest=" + c.weakest() + " falls=" + c.weakestFalls() + " looking=" + c.lookingFalls());
            if (!base.equals(c.weakest()) || c.weakestFalls() != 4) throw new AssertionError("expected the block under the sand, 4 falls");
            if (c.lookingFalls() < 1) throw new AssertionError("the looked at block should bring sand down");
        });
        server.accept("setblock " + X + " " + Y + " " + (Z + 3) + " minecraft:air destroy");
        context.waitTicks(40);
        context.runOnClient(client -> {
            // four sand blocks were standing on it; one of them now rests where the support was, the top cell is empty
            if (!client.level.getBlockState(base).is(Blocks.SAND) || !client.level.getBlockState(base.above(4)).isAir())
                throw new AssertionError("the sand did not fall as predicted");
            Modules.setEnabled(module("collapse-map"), false);
        });
        server.accept("fill " + (X - 4) + " " + Y + " " + (Z - 4) + " " + (X + 4) + " " + (Y + 5) + " " + (Z + 4) + " minecraft:air");
        server.accept("kill @e[type=minecraft:item]");
    }

    private static void pearl(ClientGameTestContext context, Consumer<String> server) {
        // a throw by hand: the real pearl must end where the module says
        server.accept("item replace entity @a hotbar.0 with minecraft:ender_pearl 4");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 5"); // lands on the platform
        context.runOnClient(client -> {
            client.player.getInventory().setSelectedSlot(0);
            Modules.setEnabled(module("pearl-escape"), true);
        });
        context.waitTicks(20);
        context.takeScreenshot("46-pearl-preview");
        double[] predicted = new double[3];
        context.runOnClient(client -> {
            var hit = ((PearlEscapeModule) module("pearl-escape")).aim();
            if (hit == null || !hit.top()) throw new AssertionError("no predicted landing");
            predicted[0] = hit.x();
            predicted[2] = hit.z();
        });
        context.getInput().pressKey(options -> options.keyUse);
        context.waitTicks(80);
        context.runOnClient(client -> {
            double error = Math.hypot(client.player.getX() - predicted[0], client.player.getZ() - predicted[2]);
            System.out.println("VISUDO-ROAD pearl predicted=" + predicted[0] + "," + predicted[2] + " real=" + client.player.position() + " error=" + error);
            if (error > 2.0) throw new AssertionError("the pearl landed " + error + " blocks from the prediction");
        });

        // low health with a husk beside: the module must get away by itself
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 0");
        server.accept("effect give @a minecraft:instant_health 1 5");
        context.waitTicks(30);
        server.accept("gamerule natural_health_regeneration false");
        server.accept("summon minecraft:husk " + (X + 0.5) + " " + Y + " " + (Z + 3.5) + " {NoAI:1b,PersistenceRequired:1b}");
        server.accept("damage @a[limit=1] 14 minecraft:generic");
        context.waitTicks(100);
        context.runOnClient(client -> {
            PearlEscapeModule m = (PearlEscapeModule) module("pearl-escape");
            double away = Math.hypot(client.player.getX() - (X + 0.5), client.player.getZ() - (Z + 3.5));
            System.out.println("VISUDO-ROAD escape thrown=" + m.thrown() + " distance from husk=" + away);
            if (m.thrown() != 1 || away < 12 || !client.player.isAlive()) throw new AssertionError("did not escape: thrown " + m.thrown() + " distance " + away);
        });
        // the throw cost 5 hp: with 1 hp left another pearl would kill, so it must stay in the hand
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 0");
        context.waitTicks(60);
        context.runOnClient(client -> {
            PearlEscapeModule m = (PearlEscapeModule) module("pearl-escape");
            int left = client.player.getInventory().getItem(0).getCount();
            System.out.println("VISUDO-ROAD escape low hp=" + client.player.getHealth() + " thrown=" + m.thrown() + " pearls=" + left);
            if (client.player.getHealth() > 5 || m.thrown() != 1 || left != 2 || !client.player.isAlive()) throw new AssertionError("threw a pearl that could kill");
            Modules.setEnabled(m, false);
            Module surround = Modules.get("surround");
            if (surround != null && surround.isEnabled()) Modules.setEnabled(surround, false);
        });
        server.accept("gamerule natural_health_regeneration true");
        server.accept("kill @e[type=minecraft:husk]");
    }
}
