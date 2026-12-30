package dev.visudo.client.army;

import com.google.gson.JsonObject;
import dev.visudo.client.Chat;
import dev.visudo.client.modules.ArmyModule;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The client's side of the army: in singleplayer (or a LAN host) the army runs in this game and the web page reads it
 * directly; on a server that has the mod, the army runs there and the page and commands talk to it through the game
 * connection. Either way the page also gets the game's own textures, so the map looks like the world.
 */
public final class ClientArmy {
    private static final Logger LOG = LoggerFactory.getLogger("visudo");

    private static volatile boolean remote;
    private static volatile RemoteBackend backend;

    private ClientArmy() {
    }

    private static final ArmyHub.Host HOST = new ArmyHub.Host() {
        @Override
        public void chat(String text) {
            Minecraft.getInstance().execute(() -> Chat.info(text));
        }

        @Override
        public void announceWeb(String url, boolean lan, int port) {
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                try {
                    mc.keyboardHandler.setClipboard(url);
                } catch (RuntimeException e) {
                    LOG.debug("No clipboard", e);
                }
                Chat.info("Veb panel: " + url + " (nusxalandi, brauzerga qo'ying)");
                if (lan) Chat.info("LAN: boshqa qurilmadan http://<bu kompyuter IP>:" + port + "/#t=... (kalit shu manzilda)");
            });
        }

        @Override
        public int maxUnits() {
            return ArmyModule.maxUnits();
        }

        @Override
        public boolean unlimitedSupply() {
            return ArmyModule.unlimitedSupply();
        }

        @Override
        public boolean autoGather() {
            return ArmyModule.autoGather();
        }

        @Override
        public String kit() {
            return ArmyModule.kit();
        }

        @Override
        public int port() {
            return ArmyModule.port();
        }

        @Override
        public boolean lan() {
            return ArmyModule.lan();
        }

        @Override
        public byte[] resource(String path) {
            return ClientArmy.resource(path);
        }
    };

    /** Registers what the client listens for. Call once from the client initializer. */
    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(ArmyNet.RES, (payload, ctx) -> ClientRpc.onAnswer(payload.text()));
    }

    /** Whether an army is running for this client, here or on the server. */
    public static boolean active() {
        return remote || ArmyHub.isRunning();
    }

    public static boolean isRemote() {
        return remote;
    }

    /** The backend the web page should read: null means the army in this game. */
    static RemoteBackend remoteBackend() {
        return backend;
    }

    /**
     * Starts the army. In singleplayer it starts at once; on a server the request goes over the connection and the
     * answer arrives in chat. Returns an error message, or null when it started (or is starting).
     */
    public static String start(Minecraft mc) {
        if (mc.player == null) return "Armiya uchun dunyoga kiring";
        MinecraftServer s = mc.getSingleplayerServer();
        if (s != null) {
            remote = false;
            ArmyHub.setHost(HOST);
            String err = ArmyHub.start(s, mc.player.getUUID());
            if (err != null) return err;
            if (ArmyModule.webOn()) ArmyHub.startWeb(true);
            return null;
        }
        if (!ClientRpc.serverHasMod()) {
            return "Bu serverda visudo yo'q. Serverning mods papkasiga shu jarni (Fabric API bilan) qo'ying; keyin /army start yoki shu modul ishlaydi";
        }
        ArmyHub.setHost(HOST);
        remote = true;
        RemoteBackend rb = new RemoteBackend();
        backend = rb;
        JsonObject o = ClientRpc.op("start");
        o.addProperty("maxUnits", ArmyModule.maxUnits());
        o.addProperty("supply", ArmyModule.unlimitedSupply() ? "unlimited" : "inventory");
        ClientRpc.send(o, 8).whenComplete((r, e) -> mc.execute(() -> {
            if (r == null || !r.ok()) {
                remote = false;
                backend = null;
                Chat.info(r == null ? "Server javob bermadi (u yerda visudo bormi?)" : r.msg());
                return;
            }
            Chat.info("Armiya serverda yoqildi. Birlik yaratish: veb panel yoki /army spawn worker 2");
            if (ArmyModule.webOn()) ArmyHub.startWeb(true, rb);
        }));
        return null;
    }

    /** Stops the army (the one in this game, or the connection to the one on the server; the server's army keeps its units). */
    public static void stop() {
        boolean wasRemote = remote;
        remote = false;
        backend = null;
        if (wasRemote) {
            ArmyHub.stopWeb();
        } else {
            ArmyHub.stop();
        }
    }

    /** Opens the web page (for whichever army is running). */
    public static void openWeb() {
        RemoteBackend rb = backend;
        if (remote && rb != null) ArmyHub.startWeb(true, rb);
        else ArmyHub.startWeb(true);
    }

    /** Runs a command for whichever army is running; the answer goes to chat when it comes from a server. */
    public static void submit(JsonObject command, Consumer<String> done, Consumer<String> failed) {
        if (!remote) {
            try {
                done.accept(ArmyHub.submit(command));
            } catch (IllegalArgumentException e) {
                failed.accept(e.getMessage() == null ? "xato" : e.getMessage());
            }
            return;
        }
        JsonObject o = ClientRpc.op("submit");
        o.add("cmd", command);
        ClientRpc.send(o, 8).whenComplete((r, e) -> Minecraft.getInstance().execute(() -> {
            if (r == null) failed.accept("server javob bermadi");
            else if (r.ok()) done.accept(r.msg());
            else failed.accept(r.msg());
        }));
    }

    private static volatile String debugText;

    /** For the game test: sends one request through the real packet path; read the answer with {@link #debugText()}. */
    public static void debugRpc(String json) {
        debugText = null;
        JsonObject o = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        ClientRpc.send(o, 20).whenComplete((r, e) -> debugText = r == null
            ? "timeout " + (e == null ? "" : String.valueOf(e.getMessage())) + "\n"
            : (r.ok() ? "ok " : "fail ") + r.msg() + (r.empty() ? " [empty]" : "") + "\n" + r.body());
    }

    /** The answer to the last {@link #debugRpc(String)} ("ok|fail|timeout message", a newline, the body), or null while it is on its way. */
    public static String debugText() {
        return debugText;
    }

    /** A game resource (blockstate, model, texture) from the loaded resource packs. {@code path} is assets/&lt;namespace&gt;/&lt;file&gt;. */
    static byte[] resource(String path) {
        String[] p = path.split("/", 3);
        if (p.length < 3 || !p[0].equals("assets")) return null;
        Identifier id;
        try {
            id = Identifier.fromNamespaceAndPath(p[1], p[2]);
        } catch (RuntimeException e) {
            return null;
        }
        Optional<Resource> r = Minecraft.getInstance().getResourceManager().getResource(id);
        if (r.isEmpty()) return null;
        try (InputStream in = r.get().open()) {
            return in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Hides the "joined the game" and advancement messages of the units from the owner's chat (they would fill it up).
     * Deaths and everything else stay. Only messages whose first argument is a unit's name are touched.
     */
    public static boolean allowChat(Component message, boolean overlay) {
        if (overlay || !active() || !ArmyModule.quiet()) return true;
        if (message.getContents() instanceof TranslatableContents tc) {
            String k = tc.getKey();
            if (k.startsWith("multiplayer.player.joined") || k.equals("multiplayer.player.left") || k.startsWith("chat.type.advancement.")) {
                Object[] a = tc.getArgs();
                if (a.length > 0) {
                    String who = a[0] instanceof Component c ? c.getString() : String.valueOf(a[0]);
                    if (who.startsWith("UFQ_")) return false;
                }
            }
        }
        return true;
    }
}
