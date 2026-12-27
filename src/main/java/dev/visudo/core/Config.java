package dev.visudo.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Saves and loads module state and settings as JSON. A damaged file is set aside, never crashes the game. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private Config() {
    }

    public static JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject mods = new JsonObject();
        for (Module m : Modules.all()) {
            JsonObject o = new JsonObject();
            if (m.persistEnabled()) o.addProperty("enabled", m.isEnabled());
            if (m.key() >= 0) o.addProperty("key", m.key());
            if (m.favorite()) o.addProperty("favorite", true);
            JsonObject s = new JsonObject();
            for (Setting<?> st : m.settings()) s.add(st.name, st.toJson());
            o.add("settings", s);
            mods.add(m.name, o);
        }
        root.add("modules", mods);
        return root;
    }

    /** Applies a saved state. Unknown modules and invalid values are skipped. Returns how many entries were skipped. */
    public static int apply(JsonObject root) {
        return apply(root, false);
    }

    /** {@code exact} - faylda "o'chiq" deb yozilgan modullar o'chiriladi ham (profil almashtirish). Tugmalar va sevimlilar unda o'zgarmaydi. */
    public static int apply(JsonObject root, boolean exact) {
        int skipped = 0;
        JsonElement modsEl = root.get("modules");
        if (modsEl == null || !modsEl.isJsonObject()) return 1;
        for (var entry : modsEl.getAsJsonObject().entrySet()) {
            Module m = Modules.get(entry.getKey());
            if (m == null || !entry.getValue().isJsonObject()) {
                skipped++;
                continue;
            }
            JsonObject o = entry.getValue().getAsJsonObject();
            JsonElement settings = o.get("settings");
            if (settings != null && settings.isJsonObject()) {
                for (var se : settings.getAsJsonObject().entrySet()) {
                    Setting<?> st = m.setting(se.getKey());
                    if (st == null || !st.fromJson(se.getValue())) skipped++;
                }
            }
            JsonElement key = o.get("key");
            if (!exact && key != null && key.isJsonPrimitive() && key.getAsJsonPrimitive().isNumber()) {
                int code = key.getAsInt();
                if (code >= 0) m.key(code);
                else skipped++;
            }
            JsonElement fav = o.get("favorite");
            if (!exact && fav != null && fav.isJsonPrimitive() && fav.getAsJsonPrimitive().isBoolean()) m.favorite(fav.getAsBoolean());
            JsonElement en = o.get("enabled");
            if (m.persistEnabled() && en != null && en.isJsonPrimitive() && en.getAsJsonPrimitive().isBoolean() && (exact || en.getAsBoolean())) {
                Modules.setEnabled(m, en.getAsBoolean());
            }
        }
        return skipped;
    }

    public static void save(Path file) throws IOException {
        write(file, toJson());
    }

    static void write(Path file, JsonObject root) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(root), StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Returns true if a file was read. A file that cannot be parsed is renamed to *.broken. */
    public static boolean load(Path file) {
        if (!Files.isRegularFile(file)) return false;
        try {
            JsonElement e = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!e.isJsonObject()) throw new JsonParseException("not an object");
            apply(e.getAsJsonObject());
            return true;
        } catch (IOException | JsonParseException e) {
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
            return false;
        }
    }
}
