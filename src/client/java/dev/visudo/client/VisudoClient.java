package dev.visudo.client;

import dev.visudo.client.gui.MenuScreen;
import dev.visudo.client.gui.WatermarkHud;
import dev.visudo.client.modules.ModuleList;
import dev.visudo.core.Config;
import dev.visudo.core.Modules;
import dev.visudo.core.Safe;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public class VisudoClient implements ClientModInitializer {
    /** Set by the /visudo menu command; the menu opens on the next tick, after the chat screen is gone. */
    static volatile boolean menuRequested;
    private static boolean menuKeyWasDown;

    private static void openMenuIfAsked(Minecraft mc) {
        boolean down = mc.getWindow() != null
            && GLFW.glfwGetKey(mc.getWindow().handle(), GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
        boolean pressed = down && !menuKeyWasDown;
        menuKeyWasDown = down;
        boolean open = (pressed && mc.screen == null && mc.player != null) || (menuRequested && mc.screen == null);
        if (open) {
            menuRequested = false;
            mc.setScreen(new MenuScreen());
        }
    }

    private static final java.util.Map<String, Boolean> BIND_DOWN = new java.util.HashMap<>();

    /** Toggles modules whose bound key was just pressed. Only while no screen is open, so typing never triggers it. */
    private static void pollBinds(Minecraft mc) {
        if (mc.getWindow() == null) return;
        boolean canAct = mc.screen == null && mc.player != null;
        for (dev.visudo.core.Module m : Modules.all()) {
            int key = m.key();
            if (key < 0) {
                BIND_DOWN.remove(m.name);
                continue;
            }
            boolean down = GLFW.glfwGetKey(mc.getWindow().handle(), key) == GLFW.GLFW_PRESS;
            boolean was = BIND_DOWN.getOrDefault(m.name, false);
            BIND_DOWN.put(m.name, down);
            if (down && !was && canAct) {
                boolean ok = Modules.toggle(m);
                String title = dev.visudo.menu.ClientModel.pretty(m.name);
                String text = !ok ? title + " yoqilmadi" : title + (m.isEnabled() ? " yoqildi" : " o'chirildi");
                int color = !ok ? 0xFF6B6B : m.isEnabled() ? 0x8CF0A0 : 0xB4B4C8;
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(text).withStyle(st -> st.withColor(color)), true);
            }
        }
    }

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
            ModuleList.registerAll();
        } catch (RuntimeException e) {
            Game.LOG.error("Modules not registered", e);
        }
        boolean firstRun = !Files.exists(configFile());
        try {
            Config.load(configFile());
        } catch (RuntimeException e) {
            Game.LOG.error("Config not loaded", e);
        }
        if (firstRun) {
            dev.visudo.core.Module watermark = Modules.get("watermark");
            if (watermark != null) Modules.setEnabled(watermark, true);
        }
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visudo", "watermark"), WatermarkHud::render);
        Modules.onChange(VisudoClient::saveConfig);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Modules.tick();
            pollBinds(client);
            openMenuIfAsked(client);
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> Commands.register(dispatcher));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> saveConfig());
        Game.LOG.info("visudo {} loaded: {} modules", FabricLoader.getInstance().getModContainer("visudo")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?"), Modules.all().size());
    }
}
