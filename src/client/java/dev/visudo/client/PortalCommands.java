package dev.visudo.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.visudo.client.modules.PortalRouterModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.route.Portal;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

/** /visudo portal <x> <z> | portal nether <x> <z> | portal portals | portal clear */
final class PortalCommands {
    private PortalCommands() {
    }

    private static PortalRouterModule router() {
        Module m = Modules.get("portal-router");
        return m instanceof PortalRouterModule r ? r : null;
    }

    private static int go(CommandContext<FabricClientCommandSource> c, boolean nether) {
        PortalRouterModule r = router();
        if (r == null || !(r.isEnabled() || Modules.setEnabled(r, true))) return Commands.fail(c.getSource(), "portal-router yoqilmadi");
        int x = IntegerArgumentType.getInteger(c, "x"), z = IntegerArgumentType.getInteger(c, "z");
        r.target(nether, x, z);
        Commands.reply(c.getSource(), "manzil: " + (nether ? "Nether " : "Overworld ") + x + " " + z);
        return 1;
    }

    private static LiteralArgumentBuilder<FabricClientCommandSource> target(LiteralArgumentBuilder<FabricClientCommandSource> node, boolean nether) {
        return node.then(ClientCommandManager.argument("x", IntegerArgumentType.integer(-30_000_000, 30_000_000))
            .then(ClientCommandManager.argument("z", IntegerArgumentType.integer(-30_000_000, 30_000_000)).executes(c -> go(c, nether))));
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        return target(ClientCommandManager.literal("portal"), false)
            .then(target(ClientCommandManager.literal("nether"), true))
            .then(ClientCommandManager.literal("clear").executes(c -> {
                PortalRouterModule r = router();
                if (r != null) r.clearTarget();
                Commands.reply(c.getSource(), "manzil o'chirildi");
                return 1;
            }))
            .then(ClientCommandManager.literal("portals").executes(c -> {
                var all = PortalRouterModule.book().all();
                Commands.reply(c.getSource(), "ma'lum portallar: " + all.size());
                for (Portal p : all) Commands.reply(c.getSource(), (p.nether() ? "Nether " : "Overworld ") + p.x() + " " + p.y() + " " + p.z());
                return 1;
            }));
    }
}
