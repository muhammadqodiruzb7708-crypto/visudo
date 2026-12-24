package dev.visudo.client;

import dev.visudo.client.gui.Hud;
import dev.visudo.client.gui.MenuScreen;
import dev.visudo.client.modules.ModuleList;
import dev.visudo.core.Config;
import dev.visudo.core.Macros;
import dev.visudo.core.Modules;
import dev.visudo.core.Safe;
import dev.visudo.core.Waypoints;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.storage.LevelResource;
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

    /** The waypoint file of the world the player is in, or null outside a world. One file per world. */
    private static volatile Path waypointFile;

    private static String worldKey(Minecraft mc) {
        String raw = "world";
        try {
            if (mc.getSingleplayerServer() != null) {
                Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).normalize();
                if (root.getFileName() != null) raw = "sp-" + root.getFileName();
            } else if (mc.getCurrentServer() != null) {
                raw = "mp-" + mc.getCurrentServer().ip;
            }
        } catch (RuntimeException e) {
            Game.LOG.warn("World name unknown, using a shared waypoint file", e);
        }
        String key = raw.replaceAll("[^A-Za-z0-9_-]", "_");
        return key.length() > 48 ? key.substring(0, 48) : key;
    }

    static void saveWaypoints() {
        Path f = waypointFile;
        if (f == null) return;
        try {
            Waypoints.shared().save(f);
        } catch (IOException | RuntimeException e) {
            Game.LOG.warn("Could not save the waypoints", e);
        }
    }

    /** Portals of the world the player is in; one file per world. */
    private static volatile Path portalFile;

    static void savePortals() {
        Path f = portalFile;
        if (f == null) return;
        try {
            dev.visudo.client.modules.PortalRouterModule.book().save(f);
        } catch (IOException | RuntimeException e) {
            Game.LOG.warn("Could not save the portals", e);
        }
    }

    private static void joinedWorld(Minecraft mc) {
        dev.visudo.core.TickRate.shared().reset();
        portalFile = FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("portals").resolve(worldKey(mc) + ".json");
        try {
            dev.visudo.client.modules.PortalRouterModule.book().load(portalFile);
        } catch (IOException | RuntimeException e) {
            Game.LOG.warn("Could not read the portals", e);
        }
        Path f = FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("waypoints").resolve(worldKey(mc) + ".json");
        waypointFile = f;
        try {
            Waypoints.shared().clear();
            Waypoints.shared().load(f);
        } catch (RuntimeException e) {
            Game.LOG.warn("Could not read the waypoints", e);
        }
    }

    private static void leftWorld() {
        saveWaypoints();
        savePortals();
        portalFile = null;
        dev.visudo.client.modules.PortalRouterModule.book().clear();
        if (dev.visudo.core.Modules.get("portal-router") instanceof dev.visudo.client.modules.PortalRouterModule r) r.clearTarget();
        waypointFile = null;
        Waypoints.shared().clear();
    }

    private static Path macroFile() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("macros.json");
    }

    static void saveMacros() {
        try {
            Macros.shared().save(macroFile());
        } catch (IOException | RuntimeException e) {
            Game.LOG.warn("Could not save the macros", e);
        }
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
        try {
            Macros.shared().load(macroFile());
        } catch (RuntimeException e) {
            Game.LOG.warn("Could not read the macros", e);
        }
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
            Identifier.fromNamespaceAndPath("visudo", "overlays"), Hud::render);
        dev.visudo.client.modules.WaypointsModule.onListChanged = VisudoClient::saveWaypoints;
        dev.visudo.client.modules.PortalRouterModule.onBookChanged = VisudoClient::savePortals;
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> joinedWorld(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            leftWorld();
            dev.visudo.core.Module army = Modules.get("army");
            if (army != null) Modules.setEnabled(army, false);
            dev.visudo.client.army.ClientArmy.stop();
        });
        dev.visudo.client.army.ClientArmy.init();
        ClientTickEvents.START_CLIENT_TICK.register(dev.visudo.client.army.Wand::tick);
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.ALLOW_GAME.register(dev.visudo.client.army.ClientArmy::allowChat);
        Modules.onChange(VisudoClient::saveConfig);
        ClientTickEvents.START_CLIENT_TICK.register(dev.visudo.client.modules.FreecamModule::beforeTick);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Modules.tick();
            pollBinds(client);
            openMenuIfAsked(client);
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> Commands.register(dispatcher));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            try {
                dev.visudo.client.modules.FpsBoostModule.restoreOnExit();
            } catch (RuntimeException e) {
                Game.LOG.warn("Could not restore the video options", e);
            }
            dev.visudo.client.army.ClientArmy.stop();
            saveConfig();
            saveWaypoints();
        });
        Game.LOG.info("visudo {} loaded: {} modules", FabricLoader.getInstance().getModContainer("visudo")
            .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?"), Modules.all().size());
    }
}
