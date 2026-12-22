package dev.visudo.client.army;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;

/**
 * How the web page (or the wand) talks to an army that lives on another machine. The client sends small JSON requests
 * ({"id":n,"op":"state|map|submit|start|stop|hello",...}); the server answers with one line of JSON (id, ok, message)
 * and then, after a newline, the body (the state or the map as JSON text). Singleplayer uses the same packets, so the path
 * that a hosted server uses is exercised in the game test too.
 */
public final class ArmyNet {
    public static final CustomPacketPayload.Type<Req> REQ = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("visudo", "army_req"));
    public static final CustomPacketPayload.Type<Res> RES = new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath("visudo", "army_res"));

    public record Req(String json) implements CustomPacketPayload {
        public static final StreamCodec<RegistryFriendlyByteBuf, Req> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(30000), Req::json, Req::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return REQ;
        }
    }

    public record Res(String text) implements CustomPacketPayload {
        public static final StreamCodec<RegistryFriendlyByteBuf, Res> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(900_000), Res::text, Res::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return RES;
        }
    }

    private ArmyNet() {
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(REQ, Req.CODEC);
        PayloadTypeRegistry.playS2C().register(RES, Res.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(REQ, (payload, ctx) -> {
            ServerPlayer p = ctx.player();
            String out;
            try {
                out = handle(ctx.server(), p, payload.json());
            } catch (RuntimeException e) {
                out = head(0, false, "server xatosi: " + e.getMessage(), false) + "\n";
            }
            ServerPlayNetworking.send(p, new Res(out));
        });
    }

    static boolean allowed(ServerPlayer p) {
        return p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER) || p.getUUID().equals(ArmyHub.ownerId());
    }

    static String head(int id, boolean ok, String msg, boolean empty) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        o.addProperty("ok", ok);
        o.addProperty("msg", msg == null ? "" : msg);
        o.addProperty("empty", empty);
        return o.toString();
    }

    private static int num(JsonObject q, String k, int d) {
        return q.has(k) && q.get(k).isJsonPrimitive() ? q.get(k).getAsInt() : d;
    }

    /** Runs one request on the server thread. The result is a head line, a newline and the body. */
    static String handle(MinecraftServer srv, ServerPlayer p, String json) {
        JsonObject q;
        try {
            q = JsonParser.parseString(json).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            return head(0, false, "so'rov noto'g'ri", false) + "\n";
        }
        int id = num(q, "id", 0);
        String op = q.has("op") ? q.get("op").getAsString() : "";
        boolean ok = allowed(p);
        if (op.equals("hello")) {
            JsonObject o = new JsonObject();
            o.addProperty("running", ArmyHub.runningFor(srv));
            o.addProperty("allowed", ok);
            o.addProperty("dedicated", srv.isDedicatedServer());
            return head(id, true, "", false) + "\n" + o;
        }
        if (!ok) return head(id, false, "ruxsat yo'q: operator bo'lishingiz kerak (yoki armiya egasi)", false) + "\n";
        try {
            switch (op) {
                case "start": {
                    ArmyHub.configure(num(q, "maxUnits", 24), q.has("supply") && "unlimited".equals(q.get("supply").getAsString()));
                    String err = ArmyHub.start(srv, p.getUUID());
                    return head(id, err == null, err == null ? "armiya yoqildi" : err, false) + "\n";
                }
                case "stop":
                    ArmyHub.stop();
                    return head(id, true, "armiya to'xtadi", false) + "\n";
                case "state":
                    return head(id, true, "", false) + "\n" + ArmyHub.stateText();
                case "map": {
                    String m = ArmyHub.mapText(num(q, "v", -1), num(q, "p", 0), num(q, "e", 0), num(q, "s", 0));
                    return m == null ? head(id, true, "", true) + "\n" : head(id, true, "", false) + "\n" + m;
                }
                case "submit": {
                    if (!ArmyHub.runningFor(srv)) return head(id, false, "armiya yoqilmagan", false) + "\n";
                    String msg = ArmyHub.submit(q.getAsJsonObject("cmd"));
                    return head(id, true, msg, false) + "\n";
                }
                default:
                    return head(id, false, "noma'lum amal: " + op, false) + "\n";
            }
        } catch (IllegalArgumentException | NullPointerException | ClassCastException e) {
            return head(id, false, e.getMessage() == null ? "xato" : e.getMessage(), false) + "\n";
        }
    }
}
