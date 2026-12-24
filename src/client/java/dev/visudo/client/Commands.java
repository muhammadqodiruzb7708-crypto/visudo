package dev.visudo.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Setting;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

/** /visudo list | menu | toggle <module> | set <module> <setting> <value> | info <module> | waypoint ... | macro ... | goto ... | stop | notebot ... | army ... | profile */
final class Commands {
    private Commands() {
    }

    static void register(CommandDispatcher<FabricClientCommandSource> d) {
        d.register(ClientCommandManager.literal("visudo")
            .then(ClientCommandManager.literal("list").executes(c -> {
                StringBuilder sb = new StringBuilder();
                for (Module m : Modules.all()) sb.append(m.isEnabled() ? "+" : "-").append(m.name).append(' ');
                reply(c.getSource(), sb.length() == 0 ? "modullar yo'q" : sb.toString().trim());
                return 1;
            }))
            .then(WaypointCommands.node())
            .then(MacroCommands.node())
            .then(GotoCommands.node())
            .then(GotoCommands.stopNode())
            .then(NotebotCommands.node())
            .then(RouteCommands.node())
            .then(BuildCommands.node())
            .then(ArmyCommands.node())
            .then(ClientCommandManager.literal("profile").executes(c -> {
                for (String line : dev.visudo.client.modules.ProfilerModule.report()) reply(c.getSource(), line);
                return 1;
            }))
            .then(ClientCommandManager.literal("menu").executes(c -> {
                VisudoClient.menuRequested = true;
                return 1;
            }))
            .then(ClientCommandManager.literal("toggle")
                .then(ClientCommandManager.argument("module", StringArgumentType.word()).executes(c -> {
                    Module m = Modules.get(StringArgumentType.getString(c, "module"));
                    if (m == null) return fail(c.getSource(), "bunday modul yo'q");
                    boolean ok = Modules.toggle(m);
                    reply(c.getSource(), m.name + (ok ? (m.isEnabled() ? " yoqildi" : " o'chirildi") : " yoqilmadi (xato)"));
                    return ok ? 1 : 0;
                })))
            .then(ClientCommandManager.literal("info")
                .then(ClientCommandManager.argument("module", StringArgumentType.word()).executes(c -> {
                    Module m = Modules.get(StringArgumentType.getString(c, "module"));
                    if (m == null) return fail(c.getSource(), "bunday modul yo'q");
                    reply(c.getSource(), m.name + ": " + m.description);
                    for (Setting<?> s : m.settings()) reply(c.getSource(), "  " + s.name + " = " + s.describe() + ": " + s.description);
                    return 1;
                })))
            .then(ClientCommandManager.literal("set")
                .then(ClientCommandManager.argument("module", StringArgumentType.word())
                    .then(ClientCommandManager.argument("setting", StringArgumentType.word())
                        .then(ClientCommandManager.argument("value", StringArgumentType.greedyString()).executes(c -> {
                            Module m = Modules.get(StringArgumentType.getString(c, "module"));
                            if (m == null) return fail(c.getSource(), "bunday modul yo'q");
                            Setting<?> s = m.setting(StringArgumentType.getString(c, "setting"));
                            if (s == null) return fail(c.getSource(), "bunday sozlama yo'q");
                            if (!s.parse(StringArgumentType.getString(c, "value"))) return fail(c.getSource(), "qiymat mos emas: " + s.describe());
                            reply(c.getSource(), m.name + "." + s.name + " = " + s.describe());
                            VisudoClient.saveConfig();
                            return 1;
                        })))))
        );
    }

    static void reply(FabricClientCommandSource src, String text) {
        src.sendFeedback(Component.literal("[visudo] " + text));
    }

    static int fail(FabricClientCommandSource src, String text) {
        src.sendError(Component.literal("[visudo] " + text));
        return 0;
    }
}
