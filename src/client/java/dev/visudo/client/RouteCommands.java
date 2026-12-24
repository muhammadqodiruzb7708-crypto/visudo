package dev.visudo.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.visudo.client.modules.AutopilotModule;
import dev.visudo.core.RoutePlan;
import dev.visudo.core.Trips.Goal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;

/** /visudo route mark | clear | play [short] | spiral <rings> | wander <radius> | mob <type> | bed */
final class RouteCommands {
    private static final int MAX_MARKS = 100, SPACING = 32, BED_RADIUS = 48;
    private static final List<Goal> MARKS = new ArrayList<>(); // o'yin yopilguncha saqlanadi
    private static String marksDim = "";

    private RouteCommands() {
    }

    private static boolean inWorld() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null;
    }

    /** Birinchi nuqtaga yo'l oladi, qolganlarini navbatga qo'yadi. */
    private static int start(CommandContext<FabricClientCommandSource> c, List<Goal> goals) {
        Goal first = goals.get(0);
        if (!AutopilotModule.goTo(first.x(), first.y(), first.z())) return Commands.fail(c.getSource(), "autopilot yoqilmadi");
        for (Goal g : goals.subList(1, goals.size())) AutopilotModule.queue(g.x(), g.y(), g.z());
        if (goals.size() > 1) Commands.reply(c.getSource(), "marshrut: " + goals.size() + " nuqta");
        return 1;
    }

    private static int play(CommandContext<FabricClientCommandSource> c, boolean shortest) {
        if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        if (MARKS.isEmpty()) return Commands.fail(c.getSource(), "avval /visudo route mark bilan nuqta belgilang");
        if (!marksDim.equals(WaypointCommands.dim(Minecraft.getInstance().level))) return Commands.fail(c.getSource(), "marshrut boshqa dunyoda: " + marksDim);
        var p = Minecraft.getInstance().player;
        return start(c, shortest ? RoutePlan.shortOrder(p.getX(), p.getZ(), MARKS) : new ArrayList<>(MARKS));
    }

    private static int mob(CommandContext<FabricClientCommandSource> c, String type) {
        if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        Minecraft mc = Minecraft.getInstance();
        Entity best = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e == mc.player || !e.isAlive() || !BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(type)) continue;
            if (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = e;
        }
        if (best == null) return Commands.fail(c.getSource(), "yaqinda bunday mob yo'q: " + type);
        return start(c, List.of(new Goal(best.getBlockX(), AutopilotModule.ANY_LEVEL, best.getBlockZ())));
    }

    private static int bed(CommandContext<FabricClientCommandSource> c) {
        if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        Minecraft mc = Minecraft.getInstance();
        BlockPos me = mc.player.blockPosition(), best = null;
        for (BlockPos at : BlockPos.betweenClosed(me.offset(-BED_RADIUS, -16, -BED_RADIUS), me.offset(BED_RADIUS, 16, BED_RADIUS))) {
            if (mc.level.getBlockState(at).is(BlockTags.BEDS) && (best == null || at.distSqr(me) < best.distSqr(me))) best = at.immutable();
        }
        if (best == null) return Commands.fail(c.getSource(), BED_RADIUS + " blok ichida karavot yo'q");
        return start(c, List.of(new Goal(best.getX(), best.getY() + 1, best.getZ())));
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("route")
            .then(ClientCommandManager.literal("mark").executes(c -> {
                if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                Minecraft mc = Minecraft.getInstance();
                String dim = WaypointCommands.dim(mc.level);
                if (!dim.equals(marksDim)) MARKS.clear();
                marksDim = dim;
                if (MARKS.size() >= MAX_MARKS) return Commands.fail(c.getSource(), "nuqtalar juda ko'p");
                MARKS.add(new Goal(mc.player.getBlockX(), (int) Math.floor(mc.player.getY() + 0.5), mc.player.getBlockZ()));
                Commands.reply(c.getSource(), "belgilandi: " + MARKS.size());
                return 1;
            }))
            .then(ClientCommandManager.literal("clear").executes(c -> {
                MARKS.clear();
                Commands.reply(c.getSource(), "marshrut tozalandi");
                return 1;
            }))
            .then(ClientCommandManager.literal("play").executes(c -> play(c, false))
                .then(ClientCommandManager.literal("short").executes(c -> play(c, true))))
            .then(ClientCommandManager.literal("spiral")
                .then(ClientCommandManager.argument("rings", IntegerArgumentType.integer(1, 5)).executes(c -> {
                    if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                    var p = Minecraft.getInstance().player;
                    return start(c, RoutePlan.spiral(p.getBlockX(), p.getBlockZ(), IntegerArgumentType.getInteger(c, "rings"), SPACING, AutopilotModule.ANY_LEVEL));
                })))
            .then(ClientCommandManager.literal("wander")
                .then(ClientCommandManager.argument("radius", IntegerArgumentType.integer(8, 500)).executes(c -> {
                    if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                    var p = Minecraft.getInstance().player;
                    return start(c, RoutePlan.wander(p.getBlockX(), p.getBlockZ(), IntegerArgumentType.getInteger(c, "radius"), 10, new Random(), AutopilotModule.ANY_LEVEL));
                })))
            .then(ClientCommandManager.literal("mob")
                .then(ClientCommandManager.argument("type", StringArgumentType.word()).executes(c -> mob(c, StringArgumentType.getString(c, "type")))))
            .then(ClientCommandManager.literal("bed").executes(RouteCommands::bed));
    }
}
