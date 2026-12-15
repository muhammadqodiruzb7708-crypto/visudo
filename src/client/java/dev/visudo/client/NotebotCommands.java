package dev.visudo.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.visudo.client.modules.NotebotModule;
import java.util.List;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** /visudo notebot list | play <song> | stop */
final class NotebotCommands {
    private NotebotCommands() {
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("notebot")
            .then(ClientCommandManager.literal("list").executes(c -> {
                List<String> songs = NotebotModule.songs();
                if (songs.isEmpty()) {
                    Commands.reply(c.getSource(), ".nbs fayllarni shu papkaga qo'ying: " + NotebotModule.songsDir());
                } else {
                    Commands.reply(c.getSource(), String.join(", ", songs));
                }
                return 1;
            }))
            .then(ClientCommandManager.literal("play")
                .then(ClientCommandManager.argument("song", StringArgumentType.greedyString()).executes(c -> {
                    if (!NotebotModule.play(StringArgumentType.getString(c, "song"))) return Commands.fail(c.getSource(), "boshlanmadi");
                    return 1;
                })))
            .then(ClientCommandManager.literal("stop").executes(c -> {
                NotebotModule.stop();
                Commands.reply(c.getSource(), "to'xtadim");
                return 1;
            }));
    }
}
