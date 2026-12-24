package dev.visudo.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.visudo.client.modules.AutoBuilderModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.schem.Schematic;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** /visudo build list | load <name> [x y z] | stop. Files live in visudo/schematics/. */
final class BuildCommands {
    private BuildCommands() {
    }

    private static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("schematics");
    }

    /** The file of that name; null when there is none. Only plain names inside the folder are accepted. */
    private static Path file(String name) {
        if (name.contains("/") || name.contains("\\") || name.contains("..")) return null;
        for (String suffix : new String[] {"", ".schem", ".litematic"}) {
            Path f = dir().resolve(name + suffix);
            if (Files.isRegularFile(f)) return f;
        }
        return null;
    }

    private static int load(CommandContext<FabricClientCommandSource> c, BlockPos at) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return Commands.fail(c.getSource(), "avval dunyoga kiring");
        String name = StringArgumentType.getString(c, "name");
        Path f = file(name);
        if (f == null) return Commands.fail(c.getSource(), "fayl topilmadi: visudo/schematics/" + name);
        Module m = Modules.get("auto-builder");
        if (!(m instanceof AutoBuilderModule builder)) return Commands.fail(c.getSource(), "auto-builder yo'q");
        BlockPos origin = at != null ? at : mc.player.blockPosition().offset(1, 0, 1);
        try (InputStream in = Files.newInputStream(f)) {
            if (!builder.start(Schematic.load(in), origin)) return Commands.fail(c.getSource(), "qurish boshlanmadi");
        } catch (IOException e) {
            return Commands.fail(c.getSource(), "chizma o'qilmadi: " + e.getMessage());
        }
        Commands.reply(c.getSource(), "qurilmoqda: " + name + ", boshlanish " + origin.getX() + " " + origin.getY() + " " + origin.getZ());
        return 1;
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("build")
            .then(ClientCommandManager.literal("list").executes(c -> {
                try (Stream<Path> files = Files.list(Files.createDirectories(dir()))) {
                    var names = files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".schem") || n.endsWith(".litematic")).sorted().toList();
                    Commands.reply(c.getSource(), names.isEmpty() ? "visudo/schematics/ bo'sh" : String.join(", ", names));
                } catch (IOException e) {
                    return Commands.fail(c.getSource(), "papka o'qilmadi: " + e.getMessage());
                }
                return 1;
            }))
            .then(ClientCommandManager.literal("stop").executes(c -> {
                Module m = Modules.get("auto-builder");
                if (m != null) Modules.setEnabled(m, false);
                Commands.reply(c.getSource(), "qurilish to'xtatildi");
                return 1;
            }))
            .then(ClientCommandManager.literal("load")
                .then(ClientCommandManager.argument("name", StringArgumentType.string()).executes(c -> load(c, null))
                    .then(ClientCommandManager.argument("x", IntegerArgumentType.integer())
                        .then(ClientCommandManager.argument("y", IntegerArgumentType.integer())
                            .then(ClientCommandManager.argument("z", IntegerArgumentType.integer()).executes(c -> load(c, new BlockPos(
                                IntegerArgumentType.getInteger(c, "x"), IntegerArgumentType.getInteger(c, "y"), IntegerArgumentType.getInteger(c, "z"))))))))); 
    }
}
