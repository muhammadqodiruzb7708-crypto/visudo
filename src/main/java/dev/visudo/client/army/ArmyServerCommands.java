package dev.visudo.client.army;

import com.google.gson.JsonObject;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import java.util.Locale;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /army, for operators, on any server that has the mod: start, stop, spawn units, make them play survival, send them away.
 * The same things the web page does, for when nobody has the page open (a hosted server, a phone without the client mod).
 */
public final class ArmyServerCommands {
    private ArmyServerCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> d, CommandBuildContext ctx, Commands.CommandSelection env) {
        d.register(Commands.literal("army").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .then(Commands.literal("start").executes(c -> start(c)))
            .then(Commands.literal("stop").executes(c -> {
                ArmyHub.stop();
                return say(c, "Armiya to'xtadi");
            }))
            .then(Commands.literal("status").executes(c -> say(c, status())))
            .then(Commands.literal("disband").executes(c -> submit(c, "{\"type\":\"disband\",\"units\":\"all\"}")))
            .then(Commands.literal("spawn")
                .then(Commands.argument("role", StringArgumentType.word())
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
                        .executes(c -> spawn(c, false, "auto")))))
            .then(Commands.literal("survive")
                .then(Commands.argument("role", StringArgumentType.word())
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
                        .executes(c -> spawn(c, true, "auto"))
                        .then(Commands.argument("goal", StringArgumentType.word())
                            .executes(c -> spawn(c, true, StringArgumentType.getString(c, "goal"))))))));
    }

    private static String status() {
        return ArmyHub.isRunning() ? "Armiya ishlayapti: " + ArmyHub.unitCount() + " ta birlik" : "Armiya yoqilmagan (/army start)";
    }

    private static int say(CommandContext<CommandSourceStack> c, String text) {
        c.getSource().sendSuccess(() -> Component.literal("[visudo] " + text), false);
        return 1;
    }

    private static int start(CommandContext<CommandSourceStack> c) {
        try {
            ServerPlayer p = c.getSource().getPlayerOrException();
            String err = ArmyHub.start(c.getSource().getServer(), p.getUUID());
            if (err != null) {
                c.getSource().sendFailure(Component.literal("[visudo] " + err));
                return 0;
            }
            return say(c, "Armiya yoqildi. Birlik yaratish: /army spawn worker 2  yoki  /army survive worker 2");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            c.getSource().sendFailure(Component.literal("[visudo] bu buyruqni o'yinchi berishi kerak"));
            return 0;
        }
    }

    private static int spawn(CommandContext<CommandSourceStack> c, boolean survive, String goal) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "spawn");
        o.addProperty("role", StringArgumentType.getString(c, "role").toLowerCase(Locale.ROOT));
        o.addProperty("count", IntegerArgumentType.getInteger(c, "count"));
        o.addProperty("survive", survive);
        o.addProperty("goal", goal);
        return run(c, o);
    }

    private static int submit(CommandContext<CommandSourceStack> c, String json) {
        return run(c, com.google.gson.JsonParser.parseString(json).getAsJsonObject());
    }

    private static int run(CommandContext<CommandSourceStack> c, JsonObject o) {
        try {
            return say(c, ArmyHub.submit(o));
        } catch (IllegalArgumentException e) {
            c.getSource().sendFailure(Component.literal("[visudo] " + e.getMessage()));
            return 0;
        }
    }
}
