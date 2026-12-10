package dev.visudo.client;

import dev.visudo.client.modules.SprintModule;
import dev.visudo.core.Config;
import dev.visudo.core.Modules;
import dev.visudo.core.Safe;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;

public class VisudoClient implements ClientModInitializer {
    static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("visudo.json");
    }

    static void saveConfig() {
        try {
            Config.save(configFile());
        } catch (IOException | RuntimeException e) {
            Game.LOG.warn("Could not save the config", e);
        }
    }

    @Override
    public void onInitializeClient() {
        Safe.install(new Game());
        try {
            Modules.register(new SprintModule());
        } catch (RuntimeException e) {
            Game.LOG.error("Modules not registered", e);
        }
        try {
            Config.load(configFile());
        } catch (RuntimeException e) {
            Game.LOG.error("Config not loaded", e);
        }
        Modules.onChange(VisudoClient::saveConfig);
        ClientTickEvents.END_CLIENT_TICK.register(client -> Modules.tick());
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> Commands.register(dispatcher));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> saveConfig());
        Game.LOG.info("visudo {} loaded: {} modules", FabricLoader.getInstance().getModContainer("visudo")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?"), Modules.all().size());
    }
}
