package dev.visudo.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.visudo.client.modules.ChatMacrosModule;
import dev.visudo.core.Macros;
import dev.visudo.menu.KeyNames;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** /visudo macro add <name> <key> <text...> | run <name> | remove <name> | list */
final class MacroCommands {
    private MacroCommands() {
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return ClientCommandManager.literal("macro")
            .then(ClientCommandManager.literal("add")
                .then(ClientCommandManager.argument("name", StringArgumentType.word())
                    .then(ClientCommandManager.argument("key", StringArgumentType.word())
                        .then(ClientCommandManager.argument("text", StringArgumentType.greedyString()).executes(c -> {
                            String name = StringArgumentType.getString(c, "name");
                            String keyText = StringArgumentType.getString(c, "key");
                            String text = StringArgumentType.getString(c, "text");
                            if (!Macros.validName(name)) return Commands.fail(c.getSource(), "nom 1-24 ta harf, raqam, _ yoki - bo'lishi kerak");
                            int key = KeyNames.code(keyText);
                            if (key == -2) return Commands.fail(c.getSource(), "tugma tanilmadi: " + keyText + " (masalan: G, F6, num1, yoq)");
                            if (!Macros.validText(text)) return Commands.fail(c.getSource(), "matn bo'sh yoki 256 belgidan uzun");
                            if (!Macros.shared().add(name, key, text)) return Commands.fail(c.getSource(), "saqlanmadi (ro'yxat to'lgan bo'lishi mumkin: " + Macros.MAX + " ta)");
                            VisudoClient.saveMacros();
                            Commands.reply(c.getSource(), name + " saqlandi" + (key >= 0 ? " (tugma " + KeyNames.name(key) + ")" : " (tugmasiz)")
                                + (dev.visudo.core.Modules.get("chat-macros") != null && dev.visudo.core.Modules.get("chat-macros").isEnabled() ? "" : "; tugma ishlashi uchun chat-macros modulini yoqing"));
                            return 1;
                        })))))
            .then(ClientCommandManager.literal("run")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(c -> {
                    String name = StringArgumentType.getString(c, "name");
                    if (Macros.shared().get(name) == null) return Commands.fail(c.getSource(), "bunday makro yo'q");
                    if (!ChatMacrosModule.run(name)) return Commands.fail(c.getSource(), "avval dunyoga kiring");
                    return 1;
                })))
            .then(ClientCommandManager.literal("remove")
                .then(ClientCommandManager.argument("name", StringArgumentType.word()).executes(c -> {
                    String name = StringArgumentType.getString(c, "name");
                    if (!Macros.shared().remove(name)) return Commands.fail(c.getSource(), "bunday makro yo'q");
                    VisudoClient.saveMacros();
                    Commands.reply(c.getSource(), name + " o'chirildi");
                    return 1;
                })))
            .then(ClientCommandManager.literal("list").executes(c -> {
                if (Macros.shared().size() == 0) {
                    Commands.reply(c.getSource(), "saqlangan makro yo'q");
                    return 1;
                }
                for (Macros.Macro m : Macros.shared().all()) {
                    Commands.reply(c.getSource(), m.name() + " [" + (m.key() >= 0 ? KeyNames.name(m.key()) : "-") + "]: " + m.text());
                }
                return 1;
            }));
    }
}
