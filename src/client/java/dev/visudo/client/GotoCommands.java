package dev.visudo.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.visudo.client.modules.AutopilotModule;
import dev.visudo.core.Waypoints;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;

/** /visudo goto <x> <y> <z> | goto xz <x> <z> | goto waypoint <name> | stop */
final class GotoCommands {
    private GotoCommands() {
    }

    private static int go(CommandContext<FabricClientCommandSource> c, int x, int y, int z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        if (!AutopilotModule.goTo(x, y, z)) return Commands.fail(c.getSource(), "autopilot yoqilmadi");
        return 1;
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("goto")
            .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                .then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
                    .then(ClientCommandManager.argument("z", IntegerArgumentType.integer()).executes(c ->
                        go(c, IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"))))))
            .then(ClientCommandManager.literal("xz")
                .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                    .then(ClientCommandManager.argument("z", IntegerArgumentType.integer()).executes(c ->
                        go(c, IntegerArgumentType.getInteger(c, "x"), AutopilotModule.ANY_LEVEL, IntegerArgumentType.getInteger(c, "z"))))))
            .then(ClientCommandManager.literal("waypoint")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(c -> {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc.player == null || mc.level == null) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                    Waypoints.Point pt = Waypoints.shared().get(StringArgumentType.getString(c, "name"));
                    if (pt == null) return Commands.fail(c.getSource(), "bunday joy yo'q");
                    if (!pt.dim().equals(WaypointCommands.dim(mc.level))) return Commands.fail(c.getSource(), "bu joy boshqa dunyoda: " + pt.dim());
                    return go(c, pt.x(), pt.y(), pt.z());
                })));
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
