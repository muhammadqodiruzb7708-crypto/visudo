package dev.visudo.client.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.visudo.client.Chat;
import dev.visudo.client.modules.ArmyModule;
import dev.visudo.core.Modules;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Modullar uchun armiya: hozirgi holat (shu o'yindagi yoki serverdagi) va buyruq berish. Chatga hech narsa yozilmaydi. */
public final class ArmyView {
    /** Bitta bot: raqami, nomi, nima qilayotgani, joni. */
    public record UnitRow(String id, String name, String role, String label, int hp, int max) {
        /** Menyuda ko'rinadigan yozuv; boshidagi raqam bo'yicha bot topiladi. */
        public String shown() {
            return id + ". " + switch (role) {
                case "soldier" -> "Askar";
                case "archer" -> "O'qchi";
                default -> "Ishchi";
            };
        }
    }

    private static final int CHUNK = 24_000;
    private static String parsed = "";
    private static JsonObject state = new JsonObject();
    private static long at;

    private ArmyView() {
    }

    private static JsonObject state() {
        long now = System.currentTimeMillis();
        if (now - at < 200) return state;
        at = now;
        RemoteBackend rb = ClientArmy.remoteBackend();
        String text = !ClientArmy.active() ? "{}" : rb != null ? rb.state() : ArmyHub.stateText();
        if (!text.equals(parsed)) {
            parsed = text;
            state = JsonParser.parseString(text).getAsJsonObject();
        }
        return state;
    }

    public static List<UnitRow> units() {
        List<UnitRow> out = new ArrayList<>();
        JsonArray a = state().getAsJsonArray("units");
        if (a == null) return out;
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            out.add(new UnitRow(o.get("id").getAsString(), o.get("name").getAsString(), o.get("role").getAsString(), o.get("label").getAsString(),
                o.get("hp").getAsInt(), o.get("max").getAsInt()));
        }
        return out;
    }

    /** Egasi hozir qaysi botning tanasida; o'z tanasida bo'lsa "". */
    public static String body() {
        JsonElement e = state().get("body");
        return e == null ? "" : e.getAsString();
    }

    /** Botlarning umumiy daftari: topilgan inshootlar, sid va hisoblangan joylar. Bo'sh bo'lishi mumkin. */
    public static JsonObject atlas() {
        JsonObject a = state().getAsJsonObject("atlas");
        return a == null ? new JsonObject() : a;
    }

    public static JsonArray missions() {
        JsonArray a = state().getAsJsonArray("missions");
        return a == null ? new JsonArray() : a;
    }

    /** Armiya o'chiq bo'lsa yoqadi. */
    public static void need() {
        if (ClientArmy.active()) return;
        ArmyModule m = ArmyModule.get();
        if (m == null || !Modules.setEnabled(m, true) || !ClientArmy.active()) throw new IllegalStateException("Armiya yoqilmadi: yakka o'yinda yoki visudo o'rnatilgan serverda ishlaydi");
    }

    /** Buyruq yuboradi; javobi ekranning burchagida ko'rinadi. */
    public static void send(JsonObject cmd) {
        need();
        ClientArmy.submit(cmd, Chat::info, Chat::error);
    }

    public static JsonObject cmd(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    /** Chizma faylini serverga ko'chiradi, keyin {@code then} ishlaydi. Yakka o'yinda papka bitta, ko'chirish kerak emas. */
    public static void share(String file, Runnable then) {
        need();
        if (!ClientArmy.isRemote()) {
            then.run();
            return;
        }
        try {
            String all = Base64.getEncoder().encodeToString(Files.readAllBytes(Blueprints.dir().resolve(file)));
            part(file, all, 0, (all.length() + CHUNK - 1) / CHUNK, then);
        } catch (IOException e) {
            throw new IllegalStateException("Fayl o'qilmadi: " + file);
        }
    }

    private static void part(String file, String all, int i, int n, Runnable then) {
        JsonObject o = ClientRpc.op("file");
        o.addProperty("name", file);
        o.addProperty("i", i);
        o.addProperty("n", n);
        o.addProperty("data", all.substring(i * CHUNK, Math.min(all.length(), (i + 1) * CHUNK)));
        ClientRpc.send(o, 10).whenComplete((r, e) -> net.minecraft.client.Minecraft.getInstance().execute(() -> {
            if (r == null || !r.ok()) Chat.error(r == null ? "Server javob bermadi" : r.msg());
            else if (i + 1 < n) part(file, all, i + 1, n, then);
            else then.run();
        }));
    }
}
