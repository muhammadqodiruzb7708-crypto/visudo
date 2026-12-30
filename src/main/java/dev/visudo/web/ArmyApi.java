package dev.visudo.web;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

/**
 * The routes of the army web console. The page itself is public (it holds no secret); every /api call needs the token
 * that the game shows in chat. Requests whose Host or Origin is not this server are refused, which stops another web
 * page from driving the army through the browser (CSRF and DNS rebinding).
 */
public final class ArmyApi implements MiniHttp.Handler {
    public interface Backend {
        /** The latest army state as JSON text. */
        String state();

        /** The map as JSON text, or null when the caller already has version {@code known} (or there is no map yet). */
        String map(int known);

        /** Like {@link #map(int)}, for a page that also tells how many block names it knows and which world epoch it has. */
        default String map(int known, int pal, int epoch) {
            return map(known);
        }

        /** Like {@link #map(int, int, int)}, for a page that also knows {@code states} block states (the full block palette). */
        default String map(int known, int pal, int epoch, int states) {
            return map(known, pal, epoch);
        }

        /** A game resource (blockstate, model or texture file) for the page, or null when there is none. {@code path} is like assets/minecraft/textures/block/stone.png. */
        default byte[] resource(String path) {
            return null;
        }

        /** Runs a command. Returns a short message; throws IllegalArgumentException with a user message when refused. */
        String submit(JsonObject command);
    }

    private static final String CSP = "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; connect-src 'self'; "
        + "frame-ancestors 'none'; base-uri 'none'; form-action 'none'";

    private final String token;
    private final Set<String> hosts;
    private final Backend backend;
    private final Function<String, byte[]> assets;
    private final Deque<Long> failures = new ArrayDeque<>();

    /** {@code hosts} are the accepted Host header values (lower case, with port); null accepts any (LAN mode). */
    public ArmyApi(String token, Set<String> hosts, Backend backend, Function<String, byte[]> assets) {
        this.token = token;
        this.hosts = hosts;
        this.backend = backend;
        this.assets = assets;
    }

    public static String newToken() {
        byte[] b = new byte[18];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static MiniHttp.Response secure(MiniHttp.Response r) {
        return r.with("X-Content-Type-Options", "nosniff").with("Cache-Control", "no-store").with("Referrer-Policy", "no-referrer")
            .with("X-Frame-Options", "DENY").with("Content-Security-Policy", CSP);
    }

    private static MiniHttp.Response error(int status, String message) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", message);
        return secure(MiniHttp.Response.json(status, o.toString()));
    }

    private boolean tokenOk(MiniHttp.Request r) {
        String given = r.header("x-token");
        if (given == null) return false;
        return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    /** True when too many wrong tokens arrived in the last minute. */
    private synchronized boolean throttled(boolean addFailure) {
        long now = System.currentTimeMillis();
        while (!failures.isEmpty() && now - failures.peekFirst() > 60_000) failures.pollFirst();
        if (addFailure) failures.addLast(now);
        return failures.size() > 20;
    }

    private static int intParam(MiniHttp.Request r, String name, int fallback) {
        try {
            return Integer.parseInt(r.query().getOrDefault(name, Integer.toString(fallback)));
        } catch (NumberFormatException ignored) {
            return fallback; // treated as "nothing known yet"
        }
    }

    /** Only blockstates, block models and block textures of a namespace, with a plain path (no dots-dots, no odd characters). */
    static boolean resourcePathOk(String p) {
        if (p == null || p.length() > 200) return false;
        return p.matches("assets/[a-z0-9_.-]+/(blockstates/[a-z0-9_./-]+\\.json|models/block/[a-z0-9_./-]+\\.json|textures/block/[a-z0-9_./-]+\\.png)") && !p.contains("..");
    }

    private static String type(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        if (path.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }

    @Override
    public MiniHttp.Response handle(MiniHttp.Request r) {
        if (hosts != null) {
            String h = r.header("host");
            if (h == null || !hosts.contains(h.toLowerCase(Locale.ROOT))) return error(403, "noto'g'ri Host");
        }
        String m = r.method();
        if (!m.equals("GET") && !m.equals("HEAD") && !m.equals("POST")) return error(405, "usul qo'llab-quvvatlanmaydi");
        String path = r.path();
        if (!path.startsWith("/api/")) {
            if (m.equals("POST")) return error(405, "usul qo'llab-quvvatlanmaydi");
            String file = path.equals("/") ? "/index.html" : path;
            byte[] data = file.contains("..") ? null : assets.apply(file);
            if (data == null) return error(404, "topilmadi");
            return secure(MiniHttp.Response.of(200, type(file), data));
        }
        if (throttled(false)) return error(429, "juda ko'p xato urinish, bir daqiqa kuting");
        if (!tokenOk(r)) {
            throttled(true);
            return error(401, "kalit noto'g'ri");
        }
        try {
            switch (path) {
                case "/api/state":
                    if (m.equals("POST")) return error(405, "usul qo'llab-quvvatlanmaydi");
                    return secure(MiniHttp.Response.json(200, backend.state()));
                case "/api/theme":
                    if (m.equals("POST")) return error(405, "usul qo'llab-quvvatlanmaydi");
                    return secure(MiniHttp.Response.json(200, dev.visudo.menu.Theme.now().css().toString()));
                case "/api/map": {
                    if (m.equals("POST")) return error(405, "usul qo'llab-quvvatlanmaydi");
                    int known = intParam(r, "v", -1), pal = Math.max(0, intParam(r, "p", 0)), epoch = intParam(r, "e", 0);
                    int states = Math.max(0, intParam(r, "s", 0));
                    String map = backend.map(known, pal, epoch, states);
                    return map == null ? secure(MiniHttp.Response.empty(204)) : secure(MiniHttp.Response.json(200, map));
                }
                case "/api/res": {
                    if (m.equals("POST")) return error(405, "usul qo'llab-quvvatlanmaydi");
                    String p = r.query().getOrDefault("p", "");
                    if (!resourcePathOk(p)) return error(400, "yo'l noto'g'ri");
                    byte[] data = backend.resource(p);
                    if (data == null) return error(404, "topilmadi");
                    return secure(MiniHttp.Response.of(200, "application/octet-stream", data));
                }
                case "/api/command": {
                    if (!m.equals("POST")) return error(405, "faqat POST");
                    String origin = r.header("origin");
                    String host = r.header("host");
                    if (origin != null && (host == null || !(origin.equalsIgnoreCase("http://" + host)))) return error(403, "noto'g'ri Origin");
                    JsonElement e;
                    try {
                        e = JsonParser.parseString(new String(r.body(), StandardCharsets.UTF_8));
                    } catch (JsonParseException ex) {
                        return error(400, "JSON noto'g'ri");
                    }
                    if (!e.isJsonObject()) return error(400, "JSON obyekt kerak");
                    String msg = backend.submit(e.getAsJsonObject());
                    JsonObject o = new JsonObject();
                    o.addProperty("ok", true);
                    o.addProperty("msg", msg == null ? "" : msg);
                    return secure(MiniHttp.Response.json(200, o.toString()));
                }
                default:
                    return error(404, "topilmadi");
            }
        } catch (IllegalArgumentException ex) {
            return error(400, ex.getMessage() == null ? "xato" : ex.getMessage());
        }
    }
}
