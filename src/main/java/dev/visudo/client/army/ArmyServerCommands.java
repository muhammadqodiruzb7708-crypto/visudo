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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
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
            .then(Commands.literal("schematic")
                .then(Commands.argument("file", StringArgumentType.string())
                    .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                        Blueprints.list().stream().map(StringArgumentType::escapeIfRequired), b))
                    .executes(c -> schematic(c, 2))
                    .then(Commands.argument("workers", IntegerArgumentType.integer(1, 8))
                        .executes(c -> schematic(c, IntegerArgumentType.getInteger(c, "workers"))))))
            .then(Commands.literal("give")
                .then(Commands.argument("item", StringArgumentType.word())
                    .executes(c -> give(c, 1))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(c -> give(c, IntegerArgumentType.getInteger(c, "count"))))))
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

    /** visudo/schematics dagi chizmani buyruq bergan joydan ikki blok narida qurdiradi. */
    private static int schematic(CommandContext<CommandSourceStack> c, int workers) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "mission");
        o.addProperty("preset", "schematic");
        o.addProperty("file", StringArgumentType.getString(c, "file"));
        net.minecraft.world.phys.Vec3 p = c.getSource().getPosition();
        com.google.gson.JsonArray at = new com.google.gson.JsonArray();
        at.add(p.x + 2);
        at.add(p.y);
        at.add(p.z + 2);
        o.add("at", at);
        o.addProperty("workers", workers);
        return run(c, o);
    }

    /** Hands an item (a mace, a spear, an axe, a shield, food...) to every unit of the army. */
    private static int give(CommandContext<CommandSourceStack> c, int count) {
        String name = StringArgumentType.getString(c, "item").toLowerCase(Locale.ROOT);
        Identifier key = Identifier.tryParse(name.contains(":") ? name : "minecraft:" + name);
        net.minecraft.world.item.Item item = key == null || !BuiltInRegistries.ITEM.containsKey(key) ? null : BuiltInRegistries.ITEM.getValue(key);
        if (item == null || item == net.minecraft.world.item.Items.AIR) {
            c.getSource().sendFailure(Component.literal("[visudo] bunday buyum yo'q: " + name));
            return 0;
        }
        int n = 0;
        for (ServerPlayer p : c.getSource().getServer().getPlayerList().getPlayers()) {
            if (!(p instanceof Bot b)) continue;
            b.getInventory().add(new net.minecraft.world.item.ItemStack(item, count));
            n++;
        }
        return say(c, n + " ta birlikka " + count + " ta " + name + " berildi");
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
