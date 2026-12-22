package dev.visudo.client.army;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/** Sends requests to the army on the server and matches the answers to them by number. */
final class ClientRpc {
    /** One answer: the head line's fields and the text after it. */
    record Reply(int id, boolean ok, String msg, boolean empty, String body) {
    }

    private static final AtomicInteger IDS = new AtomicInteger(1);
    private static final Map<Integer, CompletableFuture<Reply>> PENDING = new ConcurrentHashMap<>();

    private ClientRpc() {
    }

    /** True when the server we are connected to has the mod (and so understands the requests). */
    static boolean serverHasMod() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() != null && ClientPlayNetworking.canSend(ArmyNet.REQ);
    }

    static JsonObject op(String name) {
        JsonObject o = new JsonObject();
        o.addProperty("op", name);
        return o;
    }

    /** Sends a request; the future completes on the client thread when the answer arrives, or exceptionally after {@code seconds}. */
    static CompletableFuture<Reply> send(JsonObject req, int seconds) {
        int id = IDS.getAndIncrement();
        req.addProperty("id", id);
        CompletableFuture<Reply> f = new CompletableFuture<>();
        PENDING.put(id, f);
        f.orTimeout(seconds, TimeUnit.SECONDS).whenComplete((r, e) -> PENDING.remove(id));
        String text = req.toString();
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> {
            if (!serverHasMod()) {
                f.completeExceptionally(new IllegalStateException("serverda visudo moduli yo'q yoki aloqa uzilgan"));
                return;
            }
            ClientPlayNetworking.send(new ArmyNet.Req(text));
        });
        return f;
    }

    /** Waits for the answer on the calling thread (never the client thread). Returns null when the server did not answer in time. */
    static Reply call(JsonObject req, int seconds) {
        try {
            return send(req, seconds).get(seconds + 1L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | TimeoutException e) {
            return null;
        }
    }

    /** Called on the client thread with a whole answer from the server. */
    static void onAnswer(String text) {
        int nl = text.indexOf('\n');
        String head = nl < 0 ? text : text.substring(0, nl);
        String body = nl < 0 ? "" : text.substring(nl + 1);
        try {
            JsonObject h = JsonParser.parseString(head).getAsJsonObject();
            int id = h.get("id").getAsInt();
            Reply r = new Reply(id, h.get("ok").getAsBoolean(), h.has("msg") ? h.get("msg").getAsString() : "",
                h.has("empty") && h.get("empty").getAsBoolean(), body);
            CompletableFuture<Reply> f = PENDING.get(id);
            if (f != null) f.complete(r);
        } catch (JsonParseException | IllegalStateException | NullPointerException e) {
            // a malformed answer is ignored: the request times out
        }
    }
}
