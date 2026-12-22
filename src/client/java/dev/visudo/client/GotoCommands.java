package dev.visudo.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.visudo.client.modules.AutopilotModule;
import dev.visudo.core.Trips;
import dev.visudo.core.Waypoints;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * /visudo goto <x> <y> <z> | goto xz <x> <z> | goto waypoint <name> | goto add <x> <y> <z> | goto ahead <blocks> |
 * goto look | goto other <x> <z> | goto back | goto again | goto pause | goto resume | goto patrol | goto status |
 * goto history | stop
 */
final class GotoCommands {
    private GotoCommands() {
    }

    private static boolean inWorld() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.level != null;
    }

    private static int go(CommandContext<FabricClientCommandSource> c, int x, int y, int z) {
        if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        if (!AutopilotModule.goTo(x, y, z)) return Commands.fail(c.getSource(), "autopilot yoqilmadi");
        return 1;
    }

    private static int go(CommandContext<FabricClientCommandSource> c, Trips.Goal goal) {
        if (goal == null) return Commands.fail(c.getSource(), "hali safar bo'lmagan");
        return go(c, goal.x(), goal.y(), goal.z());
    }

    private static int arg(CommandContext<FabricClientCommandSource> c, String name) {
        return IntegerArgumentType.getInteger(c, name);
    }

    private static int pause(CommandContext<FabricClientCommandSource> c, boolean value) {
        if (!AutopilotModule.setPaused(value)) return Commands.fail(c.getSource(), "autopilot yurmayapti");
        Commands.reply(c.getSource(), value ? "pauza" : "davom etaman");
        return 1;
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("goto")
            .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                .then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
                    .then(ClientCommandManager.argument("z", IntegerArgumentType.integer()).executes(c -> go(c, arg(c, "x"), arg(c, "y"), arg(c, "z"))))))
            .then(ClientCommandManager.literal("xz")
                .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                    .then(ClientCommandManager.argument("z", IntegerArgumentType.integer()).executes(c -> go(c, arg(c, "x"), AutopilotModule.ANY_LEVEL, arg(c, "z"))))))
            .then(ClientCommandManager.literal("waypoint")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(c -> {
                    if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                    Waypoints.Point pt = Waypoints.shared().get(StringArgumentType.getString(c, "name"));
                    if (pt == null) return Commands.fail(c.getSource(), "bunday joy yo'q");
                    if (!pt.dim().equals(WaypointCommands.dim(Minecraft.getInstance().level))) return Commands.fail(c.getSource(), "bu joy boshqa dunyoda: " + pt.dim());
                    return go(c, pt.x(), pt.y(), pt.z());
                })))
            .then(ClientCommandManager.literal("add")
                .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                    .then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
                        .then(ClientCommandManager.argument("z", IntegerArgumentType.integer()).executes(c -> {
                            if (!inWorld() || !AutopilotModule.queue(arg(c, "x"), arg(c, "y"), arg(c, "z"))) return Commands.fail(c.getSource(), "qo'shib bo'lmadi");
                            Commands.reply(c.getSource(), "navbatda: " + AutopilotModule.trips().queued());
                            return 1;
                        })))))
            .then(ClientCommandManager.literal("ahead")
                .then(ClientCommandManager.argument("blocks", IntegerArgumentType.integer(1, 10000)).executes(c -> {
                    if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                    var p = Minecraft.getInstance().player;
                    return go(c, Trips.ahead(p.getX(), p.getZ(), p.getYRot(), arg(c, "blocks"), AutopilotModule.ANY_LEVEL));
                })))
            .then(ClientCommandManager.literal("look").executes(c -> {
                if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                HitResult hit = Minecraft.getInstance().player.pick(128.0, 0f, false);
                if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) return Commands.fail(c.getSource(), "blokka qarang (128 blokgacha)");
                BlockPos at = block.getBlockPos();
                return go(c, at.getX(), at.getY() + 1, at.getZ());
            }))
            .then(ClientCommandManager.literal("other")
                .then(ClientCommandManager.argument("x", IntegerArgumentType.integer(-3750000, 3750000))
                    .then(ClientCommandManager.argument("z", IntegerArgumentType.integer(-3750000, 3750000)).executes(c -> {
                        if (!inWorld()) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                        String dim = WaypointCommands.dim(Minecraft.getInstance().level);
                        if (!dim.equals("nether") && !dim.equals("overworld")) return Commands.fail(c.getSource(), "faqat overworld va Nether uchun");
                        boolean toNether = dim.equals("nether");
                        return go(c, Trips.convert(arg(c, "x"), toNether), AutopilotModule.ANY_LEVEL, Trips.convert(arg(c, "z"), toNether));
                    }))))
            .then(ClientCommandManager.literal("back").executes(c -> go(c, AutopilotModule.trips().origin())))
            .then(ClientCommandManager.literal("again").executes(c -> go(c, AutopilotModule.trips().last())))
            .then(ClientCommandManager.literal("pause").executes(c -> pause(c, true)))
            .then(ClientCommandManager.literal("resume").executes(c -> pause(c, false)))
            .then(ClientCommandManager.literal("patrol").executes(c -> {
                if (!AutopilotModule.active()) return Commands.fail(c.getSource(), "autopilot yurmayapti");
                Trips trips = AutopilotModule.trips();
                if (!trips.patrolling() && trips.queued() == 0) return Commands.fail(c.getSource(), "avval /visudo goto add bilan yana nuqta qo'shing");
                Commands.reply(c.getSource(), trips.togglePatrol() ? "patrul yoqildi" : "patrul o'chirildi");
                return 1;
            }))
            .then(ClientCommandManager.literal("status").executes(c -> {
                for (String line : AutopilotModule.status()) Commands.reply(c.getSource(), line);
                return 1;
            }))
            .then(ClientCommandManager.literal("history").executes(c -> {
                List<Trips.Goal> history = AutopilotModule.trips().history();
                if (history.isEmpty()) return Commands.fail(c.getSource(), "tarix bo'sh");
                for (Trips.Goal g : history) Commands.reply(c.getSource(), AutopilotModule.show(g));
                return 1;
            }));
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> stopNode() {
        return ClientCommandManager.literal("stop").executes(c -> {
            if (!AutopilotModule.active()) return Commands.fail(c.getSource(), "autopilot yurmayapti");
            AutopilotModule.stop();
            Commands.reply(c.getSource(), "to'xtadim");
            return 1;
        });
    }
}
