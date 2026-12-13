package dev.visudo.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.visudo.core.Waypoints;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

/** /visudo waypoint add <name> [x y z] | remove <name> | list | clear */
final class WaypointCommands {
    private WaypointCommands() {
    }

    private static String dim(Level level) {
        if (level.dimension() == Level.OVERWORLD) return "overworld";
        if (level.dimension() == Level.NETHER) return "nether";
        if (level.dimension() == Level.END) return "end";
        return "other";
    }

    private static int add(CommandContext<FabricClientCommandSource> c, boolean here) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        String name = StringArgumentType.getString(c, "name");
        if (!Waypoints.validName(name)) return Commands.fail(c.getSource(), "nom 1-24 ta harf, raqam, _ yoki - bo'lishi kerak");
        int x = here ? mc.player.getBlockX() : IntegerArgumentType.getInteger(c, "x");
        int y = here ? mc.player.getBlockY() : IntegerArgumentType.getInteger(c, "y");
        int z = here ? mc.player.getBlockZ() : IntegerArgumentType.getInteger(c, "z");
        if (!Waypoints.shared().add(name, x, y, z, dim(mc.level))) return Commands.fail(c.getSource(), "joy saqlanmadi (ro'yxat to'lgan bo'lishi mumkin: " + Waypoints.MAX + " ta)");
        VisudoClient.saveWaypoints();
        Commands.reply(c.getSource(), name + " saqlandi: " + x + " " + y + " " + z);
        return 1;
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("waypoint")
            .then(ClientCommandManager.literal("add")
                .then(ClientCommandManager.argument("name", StringArgumentType.word())
                    .executes(c -> add(c, true))
                    .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                        .then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
                            .then(ClientCommandManager.argument("z", IntegerArgumentType.integer())
                                .executes(c -> add(c, false)))))))
            .then(ClientCommandManager.literal("remove")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(c -> {
                    String name = StringArgumentType.getString(c, "name");
                    if (!Waypoints.shared().remove(name)) return Commands.fail(c.getSource(), "bunday joy yo'q");
                    VisudoClient.saveWaypoints();
                    Commands.reply(c.getSource(), name + " o'chirildi");
                    return 1;
                })))
            .then(ClientCommandManager.literal("list").executes(c -> {
                if (Waypoints.shared().size() == 0) {
                    Commands.reply(c.getSource(), "saqlangan joy yo'q");
                    return 1;
                }
                for (Waypoints.Point p : Waypoints.shared().all()) {
                    Commands.reply(c.getSource(), p.name() + ": " + p.x() + " " + p.y() + " " + p.z() + " (" + p.dim() + ")");
                }
                return 1;
            }))
            .then(ClientCommandManager.literal("clear").executes(c -> {
                Waypoints.shared().clear();
                VisudoClient.saveWaypoints();
                Commands.reply(c.getSource(), "hamma joylar o'chirildi");
                return 1;
            }));
    }
}
