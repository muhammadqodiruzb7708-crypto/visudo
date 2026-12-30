package dev.visudo.client.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.visudo.army.AiHttp;
import dev.visudo.army.AiPlanner;
import dev.visudo.army.ArmyConfig;
import dev.visudo.army.ArmyJson;
import dev.visudo.army.Blueprint;
import dev.visudo.army.Cells;
import dev.visudo.army.Cmd;
import dev.visudo.army.Formation;
import dev.visudo.army.JobSpec;
import dev.visudo.army.Kind;
import dev.visudo.army.Limits;
import dev.visudo.army.OrderKind;
import dev.visudo.army.Plan;
import dev.visudo.army.Role;
import dev.visudo.army.Scheduler;
import dev.visudo.army.Survival;
import dev.visudo.web.ArmyApi;
import dev.visudo.web.WebConsole;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The army. Units are ordinary mobs of the integrated server (so it works in singleplayer and in a world you opened
 * to LAN), made peaceful towards you and driven by this class once per server tick. Orders come from the web page,
 * the /visudo army commands and the wand; all of them end up as {@link Cmd}s in one queue that the server tick drains.
 */
public final class ArmyHub {
    private static final Logger LOG = LoggerFactory.getLogger("visudo");
    private static final Object LOCK = new Object();
    private static final String EMPTY_STATE = "{\"tick\":0,\"units\":[],\"enemies\":[],\"selected\":[],\"missions\":[],\"log\":[],\"proposal\":null,"
        + "\"ai\":{\"enabled\":false},\"limits\":{\"maxDistance\":160,\"maxVolume\":20000,\"maxEdge\":64},\"mapVer\":0,\"maxUnits\":24,"
        + "\"owner\":{\"name\":\"\",\"x\":0,\"y\":0,\"z\":0}}";

    private ArmyHub() {
    }

    record Proposal(String status, String title, String agent, Plan plan, List<String> warnings, String error, List<String> tried) {
    }

    // everything below the lock is owned by the server thread
    static volatile boolean running;
    private static boolean installed;
    private static volatile boolean pendingCleanup;
    private static MinecraftServer server;
    private static UUID ownerUuid;
    static Scheduler scheduler;
    static final Map<String, Unit> units = new LinkedHashMap<>();
    static final Set<String> selected = new LinkedHashSet<>();
    private static int nextId = 1;
    private static final Queue<Cmd> queue = new ConcurrentLinkedQueue<>();
    static ArmyConfig config = ArmyConfig.defaults();
    static String worldKey = "world";
    private static Path registryFile;
    private static boolean dirty;
    static long tick;
    /** How many bots may still join the game this tick (joining many at once would stall the server). */
    private static int joinsLeft;
    private static boolean purgePending;
    private static long lastMapTick = -1000;
    static long lastSchematicList = -1000;
    static List<String> schematics = List.of();
    private static int errors;
    static final Deque<JsonObject> log = new ArrayDeque<>();
    private static long logSeq, lastSchedSeq;

    // published for other threads
    static volatile String stateJson = EMPTY_STATE;
    static final Explored explored = new Explored();
    static volatile Snapshots.Snap snap = Snapshots.Snap.EMPTY;
    private static volatile double ownerX, ownerZ;
    /** Egasining ko'rganlari: umumiy daftarga (atlas) u ham qo'shiladi. */
    private static Sight ownerSight;
    static volatile List<String> listing = List.of();
    static volatile Proposal proposal;
    private static volatile int aiSeq;
    private static volatile WebConsole web;
    private static volatile String webNote = "";

    private static final ExecutorService AI_POOL = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "visudo-army-ai");
        t.setDaemon(true);
        return t;
    });

    private static final ArmyApi.Backend BACKEND = new ArmyApi.Backend() {
        @Override
        public String state() {
            return stateJson;
        }

        @Override
        public String map(int known) {
            return explored.json(known, 0, explored.epoch());
        }

        @Override
        public String map(int known, int pal, int epoch) {
            return explored.json(known, pal, epoch);
        }

        @Override
        public String map(int known, int pal, int epoch, int states) {
            return explored.json(known, pal, epoch, states);
        }

        @Override
        public byte[] resource(String path) {
            return host.resource(path);
        }

        @Override
        public String submit(JsonObject command) {
            return ArmyHub.submit(command);
        }
    };

    // ---- lifecycle ----

    /** Registers the server-side hooks once (from the client initializer). */
    public static void install() {
        if (installed) return;
        installed = true;
        ServerTickEvents.END_SERVER_TICK.register(ArmyHub::serverTick);
        // Botlar haqiqiy o'yinchini hech qachon yaralamaydi (o'q yo'lida turib qolsa ham); mashq jangi - egasining o'z so'rovi.
        net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents.ALLOW_DAMAGE.register((hit, source, amount) ->
            !(source.getEntity() instanceof Bot b) || !(hit instanceof ServerPlayer) || hit instanceof Bot || b.spars(hit));
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((old, now, alive) -> {
            synchronized (LOCK) {
                if (running && now.getUUID().equals(ownerUuid)) BodySwap.respawned(now);
            }
        });
        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> {
            synchronized (LOCK) {
                if (h.player.getUUID().equals(ownerUuid) && BodySwap.keeper() != null) BodySwap.back(h.player);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            synchronized (LOCK) {
                if (s == server) {
                    Mason.sweepAll(); // missiya saqlanmaydi: ustunlar dunyoda qolib ketmasin
                    goHome(s);
                }
                if (s == server && running) {
                    // the server thread is stopping this very moment: the bags are as they were
                    for (Unit u : units.values()) {
                        if (u.bot != null && !u.bot.isDeadOrDying()) u.bag = u.bot.snapshot();
                    }
                    saveRegistry();
                }
            }
        });
    }

    /** Whether the army runs for this server (the web page and the network handlers ask). */
    public static boolean runningFor(MinecraftServer s) {
        return running && server == s;
    }

    public static UUID ownerId() {
        return ownerUuid;
    }

    public static String stateText() {
        return stateJson;
    }

    public static String mapText(int known, int pal, int epoch, int states) {
        return explored.json(known, pal, epoch, states);
    }

    public static boolean isRunning() {
        return running;
    }

    /** Starts the army for a world; {@code owner} is the player the units follow and obey. Returns an error message, or null when it started. */
    public static String start(MinecraftServer s, UUID owner) {
        if (s == null || owner == null) return "Armiya uchun dunyo va egasi kerak";
        synchronized (LOCK) {
            if (running) return null;
            server = s;
            ownerUuid = owner;
            worldKey = keyOf(s);
            config = loadConfig();
            scheduler = new Scheduler(Scheduler.Config.defaults());
            scheduler.setReviewer(ArmyHub::review);
            units.clear();
            selected.clear();
            queue.clear();
            log.clear();
            logSeq = 0;
            lastSchedSeq = 0;
            nextId = 1;
            dirty = false;
            errors = 0;
            lastMapTick = -1000;
            explored.reset();
            snap = Snapshots.Snap.EMPTY;
            stateJson = EMPTY_STATE;
            proposal = null;
            loadRegistry();
            Atlas.open(s, armyDir().resolve("atlas").resolve(worldKey + ".json"));
            ownerSight = new Sight();
            purgePending = true;
            running = true;
        }
        return null;
    }

    /** Armiya to'xtashidan oldin egasi, albatta, o'z tanasi va narsalariga qaytadi. */
    private static void goHome(MinecraftServer s) {
        Guardian.clear();
        Quartermaster.releaseAll();
        ServerPlayer owner = ownerUuid == null ? null : s.getPlayerList().getPlayer(ownerUuid);
        if (owner != null && BodySwap.keeper() != null) BodySwap.back(owner);
    }

    public static void stop() {
        synchronized (LOCK) {
            if (running) {
                running = false;
                pendingCleanup = true;
                saveRegistry();
            }
        }
        stopWeb();
        stateJson = EMPTY_STATE;
        snap = Snapshots.Snap.EMPTY;
    }

    private static String keyOf(MinecraftServer s) {
        String raw = "world";
        try {
            Path root = s.getWorldPath(LevelResource.ROOT).normalize();
            if (root.getFileName() != null) raw = root.getFileName().toString();
        } catch (RuntimeException e) {
            LOG.warn("World name unknown for the army", e);
        }
        String key = raw.replaceAll("[^A-Za-z0-9_-]", "_");
        return key.length() > 48 ? key.substring(0, 48) : key;
    }

    private static Path armyDir() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo");
    }

    private static ArmyConfig loadConfig() {
        Path f = armyDir().resolve("army.json");
        try {
            if (!Files.exists(f)) {
                Files.createDirectories(f.getParent());
                Files.writeString(f, ArmyConfig.SAMPLE, StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            LOG.warn("Could not write the sample army.json", e);
        }
        return ArmyConfig.load(f);
    }

    // ---- registry (which units exist; the units themselves are saved by the game) ----

    private static void loadRegistry() {
        registryFile = armyDir().resolve("army").resolve(worldKey + ".json");
        try {
            if (!Files.exists(registryFile)) return;
            JsonObject o = JsonParser.parseString(Files.readString(registryFile, StandardCharsets.UTF_8)).getAsJsonObject();
            if (o.has("nextId")) nextId = Math.max(1, o.get("nextId").getAsInt());
            JsonArray arr = o.getAsJsonArray("units");
            if (arr == null) return;
            for (JsonElement e : arr) {
                JsonObject j = e.getAsJsonObject();
                Role r = Role.parse(j.get("role").getAsString());
                if (r == null) continue;
                String id = j.get("id").getAsString();
                String name = Bot.nameOf(r, id);
                Unit u = new Unit(id, UUIDUtil.createOfflinePlayerUUID(name), r, name);
                if (j.has("x") && j.has("y") && j.has("z")) {
                    u.lastX = j.get("x").getAsDouble();
                    u.lastY = j.get("y").getAsDouble();
                    u.lastZ = j.get("z").getAsDouble();
                }
                if (j.has("bag") && j.get("bag").isJsonObject()) u.bag = j.getAsJsonObject("bag");
                if (j.has("survive") && j.get("survive").getAsBoolean()) {
                    u.survive = true;
                    u.surv = new Survivor.State(Survival.Goal.parse(j.has("goal") ? j.get("goal").getAsString() : ""));
                    u.resume = j.has("surviving") && j.get("surviving").getAsBoolean();
                }
                units.put(u.id, u);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read the army registry", e);
        }
    }

    private static void saveRegistry() {
        if (registryFile == null) return;
        dirty = false;
        JsonObject o = new JsonObject();
        o.addProperty("nextId", nextId);
        JsonArray arr = new JsonArray();
        for (Unit u : units.values()) {
            JsonObject j = new JsonObject();
            j.addProperty("id", u.id);
            j.addProperty("uuid", u.uuid.toString());
            j.addProperty("role", u.role.key);
            j.addProperty("name", u.name);
            j.addProperty("x", u.lastX);
            j.addProperty("y", u.lastY);
            j.addProperty("z", u.lastZ);
            if (u.bag != null) j.add("bag", u.bag);
            if (u.survive) {
                j.addProperty("survive", true);
                j.addProperty("goal", u.surv != null ? u.surv.goal.key : Survival.Goal.AUTO.key);
                j.addProperty("surviving", u.order == OrderKind.SURVIVE || u.resume);
            }
            arr.add(j);
        }
        o.add("units", arr);
        try {
            Files.createDirectories(registryFile.getParent());
            Path tmp = registryFile.resolveSibling(registryFile.getFileName() + ".tmp");
            Files.writeString(tmp, o.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, registryFile, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("Could not save the army registry", e);
        }
    }

    // ---- web console ----

    static byte[] asset(String path) {
        String name = switch (path) {
            case "/index.html" -> "index.html";
            case "/app.css" -> "app.css";
            case "/app.js" -> "app.js";
            case "/tex.js" -> "tex.js";
            case "/gl.js" -> "gl.js";
            case "/ents.js" -> "ents.js";
            case "/map3d.js" -> "map3d.js";
            case "/blocks.js" -> "blocks.js";
            case "/res.js" -> "res.js";
            default -> null;
        };
        if (name == null) return null;
        try (InputStream in = ArmyHub.class.getResourceAsStream("/assets/visudo/web/" + name)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    /** Opens the web page server. {@code announce} prints the address (with its secret key) in chat. */
    public static synchronized void startWeb(boolean announce) {
        startWeb(announce, null);
    }

    /** Like {@link #startWeb(boolean)}, with the page reading from another backend (the remote one when the army lives on a server). */
    public static synchronized void startWeb(boolean announce, ArmyApi.Backend backend) {
        if (web != null) {
            if (announce) announceWeb();
            return;
        }
        try {
            web = WebConsole.start(backend != null ? backend : BACKEND, host.port(), host.lan(), ArmyHub::asset);
            if (announce) announceWeb();
        } catch (IOException | RuntimeException e) {
            LOG.warn("Army web console did not start", e);
            say("Veb panel ochilmadi: " + e.getMessage());
        }
    }

    public static synchronized void stopWeb() {
        WebConsole w = web;
        web = null;
        if (w != null) w.close();
    }

    public static String webUrl() {
        WebConsole w = web;
        if (w == null) return null;
        return w.localUrl() + "#t=" + w.token();
    }

    public static boolean webLan() {
        WebConsole w = web;
        return w != null && w.lan();
    }

    private static void announceWeb() {
        String url = webUrl();
        if (url == null) return;
        host.announceWeb(url, webLan(), web.port());
    }

    // ---- other threads: commands in ----

    static Limits limits() {
        ArmyConfig c = config;
        return new Limits(ownerX, ownerZ, c.maxDistance(), -64, 319, c.maxVolume(), 64, 40, 8, ArmyHub::blockOk);
    }

    /** Checks a JSON command (from the web page or a chat command) and queues it. Throws IllegalArgumentException with a message. */
    public static String submit(JsonObject command) {
        if (!running) throw new IllegalArgumentException("armiya yoqilmagan (army modulini yoqing)");
        Cmd cmd = Blueprints.isMission(command) ? Blueprints.mission(command, limits()) : Cmd.parse(command, limits());
        send(cmd);
        return switch (cmd) {
            case Cmd.Spawn s -> s.count() + " ta " + s.role().title.toLowerCase(Locale.ROOT) + " yaratiladi";
            case Cmd.Give g -> "buyruq: " + g.kind().title;
            case Cmd.Mission m -> "missiya navbatga qo'yildi: " + m.plan().title();
            case Cmd.Select s -> "tanlandi";
            case Cmd.Swap w -> "tana almashmoqda";
            case Cmd.Squad q -> q.on() ? "tansoqchilar chaqirildi" : "himoya to'xtadi";
            case Cmd.Cancel c -> "missiya bekor qilinadi";
            case Cmd.Disband d -> "birliklar tarqatiladi";
            case Cmd.Ai a -> "AI reja tuzmoqda";
            case Cmd.Confirm k -> k.accept() ? "reja ishga tushdi" : "reja bekor qilindi";
        };
    }

    static void send(Cmd c) {
        if (queue.size() > 200) throw new IllegalArgumentException("juda ko'p buyruq, biroz kuting");
        queue.add(c);
    }

    static Snapshots.Snap snap() {
        return snap;
    }

    public static List<String> listing() {
        return listing;
    }

    static long now() {
        return tick;
    }

    /** Plain text to the owner's chat, from any thread. */
    static void say(String text) {
        host.chat(text);
    }

    private static void toOwner(String text) {
        MinecraftServer srv = server;
        UUID id = ownerUuid;
        if (srv == null || id == null) return;
        srv.execute(() -> {
            ServerPlayer p = srv.getPlayerList().getPlayer(id);
            if (p != null) p.sendSystemMessage(Component.literal("[visudo] " + text));
        });
    }

    // ---- what the game around the army decides (the client sets this; a dedicated server keeps the defaults) ----

    /** The parts of the army that depend on who runs it: chat, the web page, limits. */
    public interface Host {
        void chat(String text);

        void announceWeb(String url, boolean lan, int port);

        int maxUnits();

        boolean unlimitedSupply();

        /** Yetishmagan materialni ishchilar o'zi topib keladimi. */
        default boolean autoGather() {
            return true;
        }

        /** Yangi jangchilarning qurol-aslahasi: basic, iron, diamond, netherite. */
        default String kit() {
            return "basic";
        }

        int port();

        boolean lan();

        /** A game resource file for the web page (blockstate, model, texture), or null. Only a client has them. */
        byte[] resource(String path);
    }

    private static volatile int serverMax = 24;
    private static volatile boolean serverUnlimited;

    /** Limits for an army that is started over the network (the client's own settings, kept within what a server should allow). */
    public static void configure(int maxUnits, boolean unlimited) {
        serverMax = Math.max(1, Math.min(48, maxUnits));
        serverUnlimited = unlimited;
    }

    private static final Host SERVER_HOST = new Host() {
        @Override
        public void chat(String text) {
            toOwner(text);
        }

        @Override
        public void announceWeb(String url, boolean lan, int port) {
        }

        @Override
        public int maxUnits() {
            return serverMax;
        }

        @Override
        public boolean unlimitedSupply() {
            return serverUnlimited;
        }

        @Override
        public int port() {
            return 8765;
        }

        @Override
        public boolean lan() {
            return false;
        }

        @Override
        public byte[] resource(String path) {
            return null;
        }
    };
    static volatile Host host = SERVER_HOST;

    public static void setHost(Host h) {
        host = h == null ? SERVER_HOST : h;
    }

    public static int maxUnits() {
        return host.maxUnits();
    }

    public static boolean unlimitedSupply() {
        return host.unlimitedSupply();
    }

    static boolean autoGather() {
        return host.autoGather();
    }

    static String kit() {
        return host.kit();
    }

    /** Materialni birga ishlatadigan ishchilar: bittasi topgan narsadan hammasi foydalanadi. */
    static List<Bot> porters() {
        List<Bot> out = new ArrayList<>();
        for (Unit u : units.values()) if (u.role == Role.WORKER && u.bot != null && !u.bot.isDeadOrDying() && u != BodySwap.keeper()) out.add(u.bot);
        return out;
    }

    static String shortName(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    // ---- blocks ----

    private static final Set<String> DENY = Set.of("air", "cave_air", "void_air", "bedrock", "barrier", "light", "structure_void", "structure_block",
        "jigsaw", "command_block", "chain_command_block", "repeating_command_block", "spawner", "trial_spawner", "vault", "tnt", "fire", "soul_fire",
        "lava", "water", "end_portal", "end_portal_frame", "nether_portal", "end_gateway", "moving_piston", "piston_head", "reinforced_deepslate",
        "test_block", "test_instance_block", "bubble_column", "dragon_egg", "sculk_sensor", "sculk_shrieker", "sculk_catalyst", "frogspawn");

    static Block blockOf(String id) {
        if (id == null) return null;
        Identifier key = Identifier.tryParse(id);
        if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) return null;
        return BuiltInRegistries.BLOCK.getValue(key);
    }

    static boolean denied(Block b) {
        return DENY.contains(shortName(b));
    }

    static boolean blockOk(String id) {
        Block b = blockOf(id);
        if (b == null || denied(b)) return false;
        BlockState st = b.defaultBlockState();
        return !st.hasBlockEntity() && st.getFluidState().isEmpty() && b.asItem() != Items.AIR;
    }

    // ---- server tick ----

    private static void serverTick(MinecraftServer srv) {
        if (pendingCleanup && srv == server) {
            synchronized (LOCK) {
                if (pendingCleanup && !running) {
                    pendingCleanup = false;
                    Mason.sweepAll();
                    goHome(srv);
                    for (Unit u : units.values()) {
                        Bot b = u.bot;
                        u.bot = null;
                        if (b == null) continue;
                        try {
                            b.setTarget(null);
                            b.getNavigation().stop();
                            if (u.glow) b.setGlowingTag(false);
                            if (!b.isDeadOrDying()) u.bag = b.snapshot();
                            b.leave();
                        } catch (RuntimeException ex) {
                            LOG.warn("Could not take {} out of the game", u.name, ex);
                        }
                    }
                    saveRegistry();
                    Atlas.close();
                }
            }
        }
        if (!running || srv != server) return;
        synchronized (LOCK) {
            if (!running) return;
            try {
                tickInner(srv);
                errors = 0;
            } catch (RuntimeException e) {
                LOG.error("Army tick failed", e);
                if (++errors >= 20) {
                    running = false;
                    say("Armiya xato tufayli to'xtadi (jurnalga qarang)");
                }
            }
        }
    }

    private static void tickInner(MinecraftServer srv) {
        tick = srv.getTickCount();
        joinsLeft = 2;
        if (purgePending) {
            purgePending = false;
            purgeLegacy(srv);
        }
        ServerPlayer owner = srv.getPlayerList().getPlayer(ownerUuid);
        if (owner == null || !(owner.level() instanceof ServerLevel lv)) return;
        ownerX = owner.getX();
        ownerZ = owner.getZ();
        boolean ownerSleeping = owner.isSleeping();
        boolean ownerDeep = ownerSleeping && owner.isSleepingLongEnough();

        Cmd c;
        while ((c = queue.poll()) != null) {
            try {
                exec(c, owner, lv);
            } catch (RuntimeException e) {
                LOG.warn("Army command failed", e);
                say("Buyruq bajarilmadi: " + e.getMessage());
            }
        }

        List<String> gone = new ArrayList<>();
        // Yo'l qidirish vaqti cheklangan: navbat har tickda keyingi birlikdan boshlanadi, hech kim doim oxirida qolmaydi.
        List<Unit> turn = new ArrayList<>(units.values());
        java.util.Collections.rotate(turn, (int) (tick % Math.max(1, turn.size())));
        for (Unit u : turn) {
            if (!link(srv, u, lv)) {
                if (u.missingTicks < 0) gone.add(u.id);
                continue;
            }
            Bot m = u.bot;
            if (m.isDeadOrDying()) continue;
            m.setRemainingFireTicks(0);
            // Units count as asleep while the owner sleeps: the game skips the night only when every player sleeps.
            if (m.mirrorsSleep() != ownerSleeping || m.mirrorsDeep() != (ownerSleeping && ownerDeep)) {
                boolean changed = m.mirrorsSleep() != ownerSleeping;
                m.mirrorSleep(ownerSleeping, ownerDeep);
                // the game counts sleepers only when told to (the owner's own bed did it before the units lay down)
                if (changed && m.level() instanceof ServerLevel sl) sl.updateSleepingPlayerList();
            }
            u.lastX = m.getX();
            u.lastY = m.getY();
            u.lastZ = m.getZ();
            u.lastLevel = m.level() instanceof ServerLevel sl ? sl : lv;
            if ((tick + u.number()) % 100 == 0) {
                com.google.gson.JsonObject now = m.snapshot();
                if (!java.util.Objects.equals(now, u.bag)) {
                    u.bag = now;
                    dirty = true;
                }
            }
            boolean want = selected.contains(u.id);
            if (want != u.glow) {
                m.setGlowingTag(want);
                u.glow = want;
            }
            m.getNavigation().keep = u.work != null && u.work.mason != null ? u.work.mason::keep : null;
            if (u == BodySwap.keeper()) {
                m.setTarget(null);
                m.getNavigation().stop();
            } else if (u.order == OrderKind.SURVIVE) Survivor.tick(u, m, u.lastLevel, owner, tick);
            else if (u.order == OrderKind.MINE || u.order == OrderKind.BUILD) Worker.tick(u, m, u.lastLevel, owner, tick);
            else Pilot.tick(u, m, u.lastLevel, owner, tick);
            if (Atlas.get() != null) Atlas.get().observe(u.id, u.name, m, u.sight, u.lastLevel, tick);
        }
        if (Atlas.get() != null) {
            if (!owner.isSpectator() && ownerSight != null) { // siz ko'rganingiz ham umumiy daftarga tushadi
                ownerSight.look(lv, owner, 14, 100, tick);
                Atlas.get().observe("owner", owner.getName().getString(), owner, ownerSight, lv, tick);
            }
            Atlas.get().tick(tick);
            if (tick % 100 == 7 && lv.dimension() != net.minecraft.world.level.Level.END) {
                int k = lv.dimension() == net.minecraft.world.level.Level.NETHER ? 8 : 1;
                Atlas.get().follow(owner.getX() * k, owner.getZ() * k);
            }
        }
        for (String id : gone) forget(id);
        Role wanted = Guardian.tick(units.values(), owner, lv, tick);
        if (wanted != null && units.size() < host.maxUnits()) {
            Set<String> before = new LinkedHashSet<>(selected);
            spawn(new Cmd.Spawn(wanted, 1), owner, lv);
            selected.clear();
            selected.addAll(before);
        }
        Mason.sweep(units.values());

        List<Scheduler.UnitView> views = new ArrayList<>();
        for (Unit u : units.values()) {
            if (u.bot == null || u.bot.isDeadOrDying()) continue;
            boolean free = u != BodySwap.keeper() && u.jobId == 0 && u.order == OrderKind.IDLE && u.engaged == null;
            views.add(new Scheduler.UnitView(u.id, u.role, u.bot.getX(), u.bot.getY(), u.bot.getZ(), free));
        }
        Scheduler.TickResult r = scheduler.tick(tick, views);
        for (Scheduler.Assignment a : r.assignments()) {
            Unit u = units.get(a.unitId());
            if (u != null) startJob(u, a.job());
        }
        for (String id : r.releases()) {
            Unit u = units.get(id);
            if (u != null) {
                u.jobId = 0;
                u.jobKind = null;
                u.idleHere();
            }
        }
        mirrorEvents();

        if (tick % 5 == 0) HubState.publish(owner, lv);
        if (tick - lastMapTick >= 10) {
            lastMapTick = tick;
            List<double[]> eyes = new ArrayList<>();
            eyes.add(new double[] {owner.getX(), owner.getZ(), 4});
            for (Unit u : units.values()) if (u.bot != null && !u.bot.isDeadOrDying()) eyes.add(new double[] {u.bot.getX(), u.bot.getZ(), 3});
            explored.update(lv, eyes, tick, 3);
        }
        if (dirty && tick % 100 == 0) saveRegistry();
    }

    /** Makes sure {@code u.bot} is a player that is in the game. Returns false when the unit is not available this tick. */
    private static boolean link(MinecraftServer srv, Unit u, ServerLevel lv) {
        Bot m = u.bot;
        // A dead player is "removed" as an entity after a second but is still in the player list: check death first.
        if (m != null && m.isDeadOrDying()) {
            if (++u.deadTicks >= 40) {
                say(u.name + " halok bo'ldi");
                logEvent("lost", 0, u.name + " halok bo'ldi");
                unlinkJob(u);
                try {
                    m.leave();
                } catch (RuntimeException ex) {
                    LOG.warn("Could not remove the dead bot {}", u.name, ex);
                }
                u.bot = null;
                if (u.survive && u.order != OrderKind.IDLE && u.care.deaths < 20) { // survivalda qaytadan tug'iladi va ishini davom ettiradi
                    u.reborn = u.order;
                    u.bag = null;
                    net.minecraft.core.BlockPos sp = srv.overworld().getRespawnData().pos();
                    u.lastX = sp.getX() + 0.5;
                    u.lastZ = sp.getZ() + 0.5;
                    srv.overworld().getChunk(sp); // balandlikni bilish uchun
                    u.lastY = srv.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sp.getX(), sp.getZ());
                    u.missingTicks = 0;
                    u.lastLookup = tick;
                    return false;
                }
                u.missingTicks = -1;
                return false;
            }
            if (u.deadTicks == 1 && u.survive) Care.died(u, m, tick);
            return true;
        }
        if (m != null && m.isRemoved()) {
            u.bot = null; // it left the game for some other reason: join again below
            unlinkJob(u);
            m = null;
        }
        if (m != null) return true;
        if (u.missingTicks < 0) return false;
        if (tick - u.lastLookup < 20 || joinsLeft <= 0) return false;
        u.lastLookup = tick;
        joinsLeft--;
        ServerPlayer same = srv.getPlayerList().getPlayerByName(u.name);
        if (same instanceof Bot ghost && ghost.isRemoved()) {
            try {
                ghost.leave(); // a left-over of a bot that is gone as an entity but still listed
            } catch (RuntimeException ex) {
                LOG.warn("Could not remove the left-over bot {}", u.name, ex);
            }
            same = srv.getPlayerList().getPlayerByName(u.name);
        }
        try {
            if (same instanceof Bot b && !b.isRemoved()) {
                u.bot = b;
            } else if (same != null) {
                say(u.name + " nomi band (shu nomli o'yinchi bor), birlik olib tashlandi");
                u.missingTicks = -1;
                return false;
            } else {
                boolean known = u.lastX != 0 || u.lastY != 0 || u.lastZ != 0;
                u.bot = known ? Bot.join(srv, lv, u.name, u.role, u.lastX, u.lastY, u.lastZ, 0.0f, u.survive, u.bag) : Bot.join(srv, lv, u.name, u.role, Double.NaN, 0, 0, 0.0f, u.survive, u.bag);
            }
        } catch (RuntimeException ex) {
            LOG.warn("Bot {} could not join", u.name, ex);
            say(u.name + " o'yinga qo'shila olmadi");
            u.missingTicks = -1;
            return false;
        }
        u.missingTicks = 0;
        u.deadTicks = 0;
        u.glow = false;
        boolean again = u.resume;
        u.idleHere();
        if (u.survive) {
            u.bot.survival = true;
            if (u.reborn != null) {
                OrderKind k = u.reborn;
                u.reborn = null;
                if (k == OrderKind.SURVIVE) again = true;
                else u.setOrder(k);
            }
            if (again) startSurvival(u, u.surv != null ? u.surv.goal : Survival.Goal.AUTO);
        }
        return true;
    }

    /** Removes what the earlier (mob-based) version left behind: tagged mobs standing around without a master. */
    private static void purgeLegacy(MinecraftServer srv) {
        for (ServerLevel l : srv.getAllLevels()) {
            for (Mob m : l.getEntities(EntityTypeTest.forClass(Mob.class), x -> x.getTags().contains(Units.LEGACY_TAG))) m.discard();
        }
    }

    /** Speedrun tugadi: o'yin o'yinchini Enddan tug'ilish joyiga qaytaradi, bot ham o'sha yerda buyruq kutadi. */
    static void finishRun(Unit u, long now) {
        ServerLevel over = u.bot.level().getServer().overworld();
        net.minecraft.core.BlockPos sp = over.getRespawnData().pos();
        over.getChunk(sp);
        int y = over.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sp.getX(), sp.getZ());
        u.bot.teleportTo(over, sp.getX() + 0.5, y, sp.getZ() + 0.5, java.util.Set.of(), 0, 0, true);
        u.idleHere();
        logEvent("speedrun", 0, u.name + " " + String.join(", ", u.run.splits));
        u.run = new Runner.State();
    }

    private static void unlinkJob(Unit u) {
        if (u.jobId != 0) scheduler.report(u.jobId, Scheduler.Result.RELEASED, "", tick);
        u.jobId = 0;
        u.jobKind = null;
        u.work = null;
    }

    private static void forget(String id) {
        Unit u = units.remove(id);
        selected.remove(id);
        dirty = true;
        if (u != null && u.jobId != 0) scheduler.report(u.jobId, Scheduler.Result.RELEASED, "", tick);
    }

    // ---- jobs <-> units ----

    static void jobDone(Unit u, String note) {
        if (u.jobId == 0) return;
        scheduler.report(u.jobId, Scheduler.Result.DONE, note, tick);
        u.jobId = 0;
        u.jobKind = null;
        u.jobUntil = 0;
        u.work = null;
    }

    static void jobFailed(Unit u, String note, boolean fatal) {
        if (u.jobId == 0) return;
        scheduler.report(u.jobId, fatal ? Scheduler.Result.FATAL : Scheduler.Result.FAILED, note, tick);
        u.jobId = 0;
        u.jobKind = null;
        u.jobUntil = 0;
        u.work = null;
    }

    static void progress(int jobId, int done, int total) {
        scheduler.progress(jobId, done, total);
    }

    private static void startJob(Unit u, Scheduler.Job job) {
        Kind k = job.spec.kind();
        ServerLevel lv = u.lastLevel != null ? u.lastLevel : (u.bot != null && u.bot.level() instanceof ServerLevel sl ? sl : null);
        if (lv == null || u.bot == null) {
            scheduler.report(job.id, Scheduler.Result.RELEASED, "", tick);
            return;
        }
        u.jobId = job.id;
        u.jobKind = k;
        u.jobUntil = 0;
        switch (k) {
            case MOVE, ATTACK_MOVE, GUARD -> {
                u.setOrder(k == Kind.MOVE ? OrderKind.MOVE : k == Kind.ATTACK_MOVE ? OrderKind.ATTACK_MOVE : OrderKind.GUARD);
                u.tx = job.ax;
                u.tz = job.az;
                u.ty = Units.groundY(lv, job.ax, job.az, job.ay);
                if (k == Kind.GUARD) {
                    u.radius = job.spec.radius() > 0 ? job.spec.radius() : 8;
                    u.jobUntil = job.spec.seconds() > 0 ? tick + job.spec.seconds() * 20L : 0;
                }
            }
            case MINE, BUILD -> {
                String[] note = {""};
                Worker.Task t = Worker.create(job, note);
                if (t == null) {
                    u.jobId = 0;
                    u.jobKind = null;
                    scheduler.report(job.id, Scheduler.Result.FATAL, note[0], tick);
                    return;
                }
                u.setOrder(k == Kind.MINE ? OrderKind.MINE : OrderKind.BUILD);
                u.work = t;
                scheduler.progress(job.id, 0, t.total());
            }
        }
    }

    /** After a mission: looks at the world and asks for repair jobs where the result is not what was planned. */
    private static List<JobSpec> review(Scheduler.Mission m) {
        Unit any = null;
        for (Unit u : units.values()) if (u.lastLevel != null) any = u;
        ServerLevel lv = any == null ? null : any.lastLevel;
        if (lv == null) return List.of();
        List<JobSpec> fix = new ArrayList<>();
        List<String> mineIds = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        // Cells that a build job of the same mission fills again are not "left over" after the clearing job.
        List<JobSpec> builds = new ArrayList<>();
        for (Scheduler.Job j : m.jobs()) if (j.spec.kind() == Kind.BUILD) builds.add(j.spec);
        for (Scheduler.Job j : m.jobs()) {
            JobSpec s = j.spec;
            if (j.status() != Scheduler.Status.DONE || !s.kind().usesBox() || !seen.add(s.id())) continue;
            if (s.kind() == Kind.MINE && remainingMine(lv, s, builds)) {
                String id = "fix-" + s.id();
                mineIds.add(id);
                fix.add(s.blueprint() != null ? JobSpec.clearFor(id, "Tuzatish: " + s.title(), s.blueprint(), 1, List.of())
                    : JobSpec.mine(id, "Tuzatish: " + s.title(), s.box(), s.shape(), 1, List.of()));
            }
        }
        seen.clear();
        for (Scheduler.Job j : m.jobs()) {
            JobSpec s = j.spec;
            if (j.status() != Scheduler.Status.DONE || s.kind() != Kind.BUILD || !seen.add(s.id())) continue;
            if (s.blueprint() != null) {
                if (!s.wet() && missing(lv, s.blueprint(), s.box()) > 0) fix.add(JobSpec.blueprint("fix-" + s.id(), "Tuzatish: " + s.title(), s.box(), s.blueprint(), 1, mineIds));
            } else if (missingBuild(lv, s)) fix.add(JobSpec.build("fix-" + s.id(), "Tuzatish: " + s.title(), s.box(), s.shape(), s.block(), 1, mineIds));
        }
        return fix;
    }

    private static boolean remainingMine(ServerLevel lv, JobSpec s, List<JobSpec> builds) {
        int[] cells = Cells.list(s.box(), s.box(), s.shape(), true);
        cells:
        for (int i = 0; i < cells.length; i += 3) {
            for (JobSpec b : builds) {
                if (b.blueprint() != null) {
                    if (b.blueprint().at(cells[i], cells[i + 1], cells[i + 2]) != null) continue cells;
                } else if (b.box().contains(cells[i], cells[i + 1], cells[i + 2]) && b.shape().contains(b.box(), cells[i], cells[i + 1], cells[i + 2])) continue cells;
            }
            BlockPos p = new BlockPos(cells[i], cells[i + 1], cells[i + 2]);
            if (lv.isOutsideBuildHeight(p.getY()) || !lv.hasChunkAt(p)) continue;
            BlockState st = lv.getBlockState(p);
            if (!st.isAir() && !st.hasBlockEntity() && st.getDestroySpeed(lv, p) >= 0) return true;
        }
        return false;
    }

    /** Chizmaning shu qismida nechta katak hali bo'sh. */
    private static int missing(ServerLevel lv, Blueprint plan, dev.visudo.army.Box part) {
        int n = 0;
        for (Blueprint.Cell c : plan.in(part)) {
            BlockPos p = new BlockPos(c.x(), c.y(), c.z());
            if (!lv.isOutsideBuildHeight(p.getY()) && lv.hasChunkAt(p) && !Worker.matches(plan, p, lv.getBlockState(p))) n++;
        }
        return n;
    }

    private static boolean missingBuild(ServerLevel lv, JobSpec s) {
        Block b = blockOf(s.block());
        if (b == null) return false;
        int[] cells = Cells.list(s.box(), s.box(), s.shape(), false);
        for (int i = 0; i < cells.length; i += 3) {
            BlockPos p = new BlockPos(cells[i], cells[i + 1], cells[i + 2]);
            if (lv.isOutsideBuildHeight(p.getY()) || !lv.hasChunkAt(p)) continue;
            BlockState st = lv.getBlockState(p);
            if (!st.is(b) && (st.isAir() || st.canBeReplaced())) return true;
        }
        return false;
    }

    // ---- commands ----

    private static List<Unit> resolve(Cmd.Sel sel, boolean needMob) {
        List<Unit> out = new ArrayList<>();
        switch (sel.scope()) {
            case "all" -> out.addAll(units.values());
            case "selected" -> {
                for (String id : selected) {
                    Unit u = units.get(id);
                    if (u != null) out.add(u);
                }
            }
            case "role" -> {
                for (Unit u : units.values()) if (u.role == sel.role()) out.add(u);
            }
            default -> {
                for (String id : sel.ids()) {
                    Unit u = units.get(id);
                    if (u != null) out.add(u);
                }
            }
        }
        out.remove(BodySwap.keeper()); // egasining tanasini saqlayotgan bot buyruq olmaydi
        if (needMob) out.removeIf(u -> u.bot == null || u.bot.isDeadOrDying());
        return out;
    }

    private static void exec(Cmd c, ServerPlayer owner, ServerLevel lv) {
        if (c instanceof Cmd.Spawn s) spawn(s, owner, lv);
        else if (c instanceof Cmd.Give g) give(g);
        else if (c instanceof Cmd.Mission m) mission(m);
        else if (c instanceof Cmd.Select s) select(s);
        else if (c instanceof Cmd.Cancel x) cancel(x);
        else if (c instanceof Cmd.Swap w) swap(w, owner);
        else if (c instanceof Cmd.Squad q) {
            Guardian.set(q.on() ? new Guardian.Squad(q.soldiers(), q.archers(), q.radius()) : null);
            if (!q.on()) for (Unit u : units.values()) if (u.order == OrderKind.PROTECT) u.idleHere();
        }
        else if (c instanceof Cmd.Disband d) disband(d);
        else if (c instanceof Cmd.Ai a) startAi(a, owner, lv);
        else if (c instanceof Cmd.Confirm k) confirm(k);
    }

    private static void swap(Cmd.Swap w, ServerPlayer owner) {
        if (w.unit().equals("back")) {
            say(BodySwap.back(owner));
            return;
        }
        Unit u = w.unit().equals("next") ? BodySwap.neighbour(units.values(), 1) : w.unit().equals("prev") ? BodySwap.neighbour(units.values(), -1) : units.get(w.unit());
        if (u == null) {
            say("Bunday bot yo'q");
            return;
        }
        releaseJob(u);
        say(BodySwap.into(u, owner));
        saveRegistry();
    }

    private static void spawn(Cmd.Spawn s, ServerPlayer owner, ServerLevel lv) {
        int can = Math.min(s.count(), host.maxUnits() - units.size());
        if (can <= 0) {
            say("Birliklar chegarasiga yetdingiz (" + host.maxUnits() + ")");
            return;
        }
        MinecraftServer srv = lv.getServer();
        Vec3 look = owner.getLookAngle();
        double cx = owner.getX() + look.x * 4, cz = owner.getZ() + look.z * 4;
        List<double[]> slots = Formation.spread(cx, cz, can, 1.6);
        selected.clear();
        int made = 0;
        for (double[] p : slots) {
            String id = Integer.toString(nextId);
            String name = Bot.nameOf(s.role(), id);
            nextId++;
            if (srv.getPlayerList().getPlayerByName(name) != null) continue;
            double y = Units.groundY(lv, p[0], p[1], owner.getY());
            Bot bot;
            try {
                bot = Bot.join(srv, lv, name, s.role(), p[0], y, p[1], owner.getYRot(), s.survive());
            } catch (RuntimeException ex) {
                LOG.warn("Bot {} could not join", name, ex);
                say(name + " o'yinga qo'shila olmadi");
                continue;
            }
            Unit u = new Unit(id, bot.getUUID(), s.role(), name);
            u.bot = bot;
            u.lastLevel = lv;
            u.lastX = p[0];
            u.lastY = y;
            u.lastZ = p[1];
            u.idleHere();
            if (s.survive()) startSurvival(u, s.goal());
            units.put(id, u);
            selected.add(id);
            made++;
        }
        dirty = true;
        if (made > 0) {
            saveRegistry();
            logEvent("spawn", 0, made + " ta " + s.role().title.toLowerCase(Locale.ROOT) + " yaratildi");
        }
    }

    /** From now on the unit plays survival by itself: it makes its own tools and armour and explores. */
    private static void startSurvival(Unit u, Survival.Goal goal) {
        u.survive = true;
        if (u.bot != null) u.bot.survival = true;
        u.setOrder(OrderKind.SURVIVE);
        if (u.surv == null) u.surv = new Survivor.State(goal);
        else {
            u.surv.goal = goal;
            u.surv.act = null;
        }
        u.resume = true;
        u.label = OrderKind.SURVIVE.title;
        dirty = true;
    }

    private static void releaseJob(Unit u) {
        if (u.jobId != 0) {
            scheduler.report(u.jobId, Scheduler.Result.RELEASED, "", tick);
            u.jobId = 0;
            u.jobKind = null;
            u.jobUntil = 0;
            u.work = null;
        }
    }

    private static void give(Cmd.Give g) {
        List<Unit> us = resolve(g.sel(), true);
        if (us.isEmpty()) {
            say("Birlik tanlanmagan (xaritada tortib tanlang yoki tayoqcha bilan havoga o'ng tugma)");
            return;
        }
        OrderKind k = g.kind();
        if (k == OrderKind.SPAR || k == OrderKind.ATTACK_MOVE || k == OrderKind.GUARD || k == OrderKind.ATTACK || k == OrderKind.PATROL) {
            us.removeIf(u -> !u.role.fights());
            if (us.isEmpty()) {
                say("Ishchilar jang qilmaydi");
                return;
            }
        }
        if (k == OrderKind.FARM) {
            us.removeIf(u -> u.role != Role.WORKER);
            if (us.isEmpty()) {
                say("Dehqonchilikni faqat ishchilar qiladi");
                return;
            }
        }
        for (Unit u : us) releaseJob(u);
        switch (k) {
            case IDLE -> {
                for (Unit u : us) u.idleHere();
            }
            case FOLLOW -> {
                for (Unit u : us) u.setOrder(OrderKind.FOLLOW);
            }
            case GEAR, SPAR -> {
                for (Unit u : us) u.setOrder(k);
            }
            case SPEEDRUN -> {
                for (Unit u : us) {
                    u.survive = true; // ochlik va o'lim haqiqiy; halok bo'lsa, tug'ilish joyidan davom etadi
                    if (u.bot != null) u.bot.survival = true;
                    u.care.deaths = 0;
                    u.run = new Runner.State();
                    u.setOrder(k);
                }
            }
            case SCOUT -> {
                for (Unit u : us) {
                    u.setOrder(k);
                    u.survey = new Surveyor.State();
                    u.tx = g.hasPoint() ? g.x() : ownerX;
                    u.tz = g.hasPoint() ? g.z() : ownerZ;
                    u.radius = g.radius();
                }
            }
            case SURVIVE -> {
                Survival.Goal goal = Survival.Goal.parse(g.target());
                for (Unit u : us) startSurvival(u, goal);
            }
            case ATTACK -> {
                UUID id;
                try {
                    id = UUID.fromString(g.target());
                } catch (IllegalArgumentException e) {
                    say("Nishon noto'g'ri");
                    return;
                }
                for (Unit u : us) {
                    u.setOrder(OrderKind.ATTACK);
                    u.attackTarget = id;
                }
            }
            case PATROL -> {
                for (Unit u : us) {
                    u.setOrder(OrderKind.PATROL);
                    u.patrol = new ArrayList<>();
                    for (double[] p : g.points()) {
                        double y = p[3] == 1 ? p[1] : Units.groundY(u.lastLevel, p[0], p[2], u.bot.getY());
                        u.patrol.add(new double[] {p[0], y, p[2]});
                    }
                    u.patrolIdx = 0;
                }
            }
            default -> {
                double[][] pos = new double[us.size()][];
                for (int i = 0; i < pos.length; i++) pos[i] = new double[] {us.get(i).bot.getX(), us.get(i).bot.getZ()};
                List<double[]> slots = k == OrderKind.GUARD || k == OrderKind.FARM || k == OrderKind.FISH ? List.of() : Formation.spread(g.x(), g.z(), us.size(), 1.7);
                int[] as = k == OrderKind.GUARD || k == OrderKind.FARM || k == OrderKind.FISH ? null : Formation.assign(pos, slots);
                for (int i = 0; i < us.size(); i++) {
                    Unit u = us.get(i);
                    double sx = g.x(), sz = g.z();
                    if (as != null && as[i] >= 0) {
                        sx = slots.get(as[i])[0];
                        sz = slots.get(as[i])[1];
                    }
                    u.setOrder(k);
                    u.tx = sx;
                    u.tz = sz;
                    u.ty = g.hasY() ? g.y() : Units.groundY(u.lastLevel, sx, sz, u.bot.getY());
                    if (k == OrderKind.GUARD || k == OrderKind.FARM || k == OrderKind.FISH) u.radius = g.radius();
                    u.label = k.title;
                }
            }
        }
    }

    private static void mission(Cmd.Mission m) {
        ServerPlayer owner = server == null ? null : server.getPlayerList().getPlayer(ownerUuid);
        dev.visudo.army.Plan p = owner != null && owner.level() instanceof ServerLevel lv ? Blueprints.onGround(lv, m.plan()) : m.plan();
        Scheduler.Mission ms = scheduler.submit(p, tick, m.maxUnits());
        for (String w : m.warnings()) say("Eslatma: " + w);
        say("Missiya #" + ms.id + ": " + ms.title + " (" + ms.jobs().size() + " ta ish)");
        Blueprint plan = blueprintOf(ms);
        if (plan != null) sayMaterials(plan, owner);
    }

    private static Blueprint blueprintOf(Scheduler.Mission m) {
        for (Scheduler.Job j : m.jobs()) if (j.spec.blueprint() != null) return j.spec.blueprint();
        return null;
    }

    /** Chizmaga yetishmayotgan materiallarni aytadi (dunyoda allaqachon turgan bloklar hisobga olinadi). */
    private static void sayMaterials(Blueprint plan, ServerPlayer owner) {
        if (owner == null) return;
        Map<net.minecraft.world.item.Item, Integer> need = new LinkedHashMap<>();
        for (Blueprint.Cell c : plan.cells()) {
            BlockPos p = new BlockPos(c.x(), c.y(), c.z());
            Blueprints.Want w = Blueprints.want(c.state());
            BlockPos half = Blueprints.otherHalf(p, w.state());
            // ikki katakli blok bitta buyumdan quriladi: ikkinchi yarmi (kaliti katta bo'lgani) sanalmaydi
            if (half != null && plan.at(half.getX(), half.getY(), half.getZ()) != null && half.compareTo(p) < 0) continue;
            if (owner.level().hasChunkAt(p) && Worker.matches(plan, p, owner.level().getBlockState(p))) continue;
            need.merge(w.item(), w.cost(), Integer::sum);
        }
        need.computeIfPresent(net.minecraft.world.item.Items.WATER_BUCKET, (item, n) -> 1); // bitta chelak hamma suvga yetadi
        Map<String, Integer> lack = new LinkedHashMap<>();
        need.forEach((item, n) -> {
            int have = Mason.count(owner, item);
            if (have < n) lack.put(BuiltInRegistries.ITEM.getKey(item).getPath(), n - have);
        });
        say(lack.isEmpty() ? "Hamma material yetarli" : "Yetishmaydi: " + Blueprints.amounts(lack));
    }

    private static void select(Cmd.Select s) {
        List<Unit> us = resolve(s.sel(), false);
        switch (s.mode()) {
            case "clear" -> selected.clear();
            case "add" -> {
                for (Unit u : us) selected.add(u.id);
            }
            case "remove" -> {
                for (Unit u : us) selected.remove(u.id);
            }
            case "toggle" -> {
                for (Unit u : us) if (!selected.remove(u.id)) selected.add(u.id);
            }
            default -> {
                selected.clear();
                for (Unit u : us) selected.add(u.id);
            }
        }
    }

    private static void cancel(Cmd.Cancel c) {
        List<String> ids = scheduler.cancel(c.mission(), tick);
        for (String id : ids) {
            Unit u = units.get(id);
            if (u != null) {
                u.jobId = 0;
                u.jobKind = null;
                u.idleHere();
            }
        }
    }

    private static void disband(Cmd.Disband d) {
        int n = 0;
        for (Unit u : new ArrayList<>(resolve(d.sel(), false))) {
            releaseJob(u);
            if (u.bot != null) {
                try {
                    u.bot.leave();
                } catch (RuntimeException ex) {
                    LOG.warn("Could not remove {}", u.name, ex);
                }
                u.bot = null;
            }
            units.remove(u.id);
            selected.remove(u.id);
            n++;
        }
        dirty = true;
        saveRegistry();
        say(n + " ta birlik tarqatildi");
    }

    // ---- AI ----

    private static void startAi(Cmd.Ai a, ServerPlayer owner, ServerLevel lv) {
        List<AiPlanner.Agent> agents = config.agents();
        int mine = ++aiSeq;
        if (agents.isEmpty()) {
            proposal = new Proposal("error", "", "", null, List.of(), "AI agent sozlanmagan: visudo/army.json faylida \"ai\" bo'limini to'ldiring", List.of());
            return;
        }
        proposal = new Proposal("thinking", "", "", null, List.of(), "", List.of());
        String ctx = String.format(Locale.ROOT, "The player stands at x=%.0f y=%.0f z=%.0f and looks %s. Ground level near the player is y=%d.",
            owner.getX(), owner.getY(), owner.getZ(), owner.getDirection().getName(), (int) Units.groundY(lv, owner.getX(), owner.getZ(), owner.getY()));
        Limits lim = limits();
        String prompt = a.prompt();
        AI_POOL.execute(() -> {
            Proposal result;
            try {
                AiPlanner.Result r = AiPlanner.plan(agents, new AiHttp(), System::getenv, prompt, ctx, lim);
                result = new Proposal("ready", r.plan().title(), r.agent(), r.plan(), r.warnings(), "", r.tried());
                say("AI reja tayyor: " + r.plan().title() + " (" + r.plan().jobs().size() + " ta ish). /visudo army confirm yoki panelda tasdiqlang");
            } catch (AiPlanner.PlanException e) {
                result = new Proposal("error", "", "", null, List.of(), e.getMessage(), e.tried());
            } catch (RuntimeException e) {
                result = new Proposal("error", "", "", null, List.of(), String.valueOf(e.getMessage()), List.of());
            }
            if (mine == aiSeq) proposal = result;
        });
    }

    private static void confirm(Cmd.Confirm k) {
        Proposal p = proposal;
        if (p == null || !p.status().equals("ready") || p.plan() == null) {
            say("Tasdiqlanadigan reja yo'q");
            return;
        }
        proposal = null;
        if (!k.accept()) {
            say("Reja bekor qilindi");
            return;
        }
        for (String w : p.warnings()) say("Eslatma: " + w);
        Scheduler.Mission ms = scheduler.submit(p.plan(), tick, 0);
        say("Missiya #" + ms.id + ": " + ms.title);
    }

    // ---- log, state ----

    private static void logEvent(String type, int mission, String text) {
        JsonObject o = new JsonObject();
        o.addProperty("seq", ++logSeq);
        o.addProperty("tick", tick);
        o.addProperty("type", type);
        o.addProperty("mission", mission);
        o.addProperty("text", text);
        log.addLast(o);
        while (log.size() > 60) log.removeFirst();
    }

    /** Chizma missiyasi tugagach, nechta blok qo'yilmay qolganini ochiq aytadi. */
    private static void sayResult(int mission) {
        Scheduler.Mission m = scheduler.mission(mission);
        Blueprint plan = m == null ? null : blueprintOf(m);
        ServerPlayer owner = plan == null || server == null ? null : server.getPlayerList().getPlayer(ownerUuid);
        if (owner == null || !(owner.level() instanceof ServerLevel lv)) return;
        Mason.closeDoors(lv, plan);
        Mason.wake(lv, plan);
        int left = missing(lv, plan, plan.box);
        say(plan.name + ": " + (plan.cells().size() - left) + "/" + plan.cells().size() + " blok joyida" + (left == 0 ? "" : ", " + left + " tasi qo'yilmadi"));
    }

    private static void mirrorEvents() {
        for (Scheduler.Event e : scheduler.events()) {
            if (e.seq() <= lastSchedSeq) continue;
            lastSchedSeq = e.seq();
            logEvent(e.type(), e.mission(), e.text());
            switch (e.type()) {
                case "final" -> {
                    say(e.text());
                    sayResult(e.mission());
                }
                case "fail", "cancel", "review" -> say(e.text());
                default -> {
                }
            }
        }
    }

    /** For the game test: the units as (role, x, y, z, alive) rows. */
    static java.util.Collection<Unit> unitsForTest() {
        return units.values();
    }

    public static List<String> debugUnits() {
        synchronized (LOCK) {
            List<String> out = new ArrayList<>();
            for (Unit u : units.values()) {
                Bot m = u.bot;
                Worker.Task w = u.work;
                String work = w == null ? "-" : (w.mine ? "mine" : "build") + ":" + w.idx + "/" + w.total() + " done=" + w.done + " skipped=" + w.skipped
                    + " approach=" + w.approachTicks + " blocked=" + w.blockedTicks + " progress=" + w.progress + " stand=" + (w.stand == null ? "-" : w.stand.toShortString().replace(",", " "))
                    + (w.mason == null ? "" : Mason.debug(w.mason));
                out.add(u.id + "," + u.role.key + "," + (m == null ? "-" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", m.getX(), m.getY(), m.getZ()))
                    + "," + u.order.key + "," + (m != null && m.isAlive()) + "," + u.label + "," + work + "," + (m == null ? "-" : m.getGameProfile().name()));
            }
            return out;
        }
    }

    /** For the game test: survival units as rows id, role, goal, order, milestones (joined with +), bag (k=n;...), x, y, z, alive, stage, label. */
    public static List<String> debugSurvival() {
        synchronized (LOCK) {
            List<String> out = new ArrayList<>();
            for (Unit u : units.values()) {
                if (!u.survive || u.surv == null) continue;
                Bot m = u.bot;
                StringBuilder bag = new StringBuilder();
                for (var en : u.surv.inv.entrySet()) {
                    if (bag.length() > 0) bag.append(';');
                    bag.append(en.getKey()).append('=').append(en.getValue());
                }
                out.add(u.id + "," + u.role.key + "," + u.surv.goal.key + "," + u.order.key + "," + String.join("+", u.surv.milestones) + "," + bag
                    + "," + (m == null ? "-,-,-" : String.format(Locale.ROOT, "%.1f,%.1f,%.1f", m.getX(), m.getY(), m.getZ()))
                    + "," + (m != null && m.isAlive()) + "," + u.surv.stage + "," + u.label.replace(',', ' ') + "," + (m == null ? "-" : m.getGameProfile().name()));
            }
            return out;
        }
    }

    public static int unitCount() {
        synchronized (LOCK) {
            return units.size();
        }
    }

    public static int webPort() {
        WebConsole w = web;
        return w == null ? -1 : w.port();
    }

    public static String webToken() {
        WebConsole w = web;
        return w == null ? null : w.token();
    }
}
