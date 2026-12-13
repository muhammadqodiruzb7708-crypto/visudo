package dev.visudo.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** Chat lines (or commands) saved under a name and, if wanted, a key. Saved as JSON. Contains no game classes. */
public final class Macros {
    public static final int MAX = 30, MAX_TEXT = 256;
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_\\-]{1,24}");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Macros SHARED = new Macros();

    /** {@code key} is a GLFW key code, or -1 for "no key". */
    public record Macro(String name, int key, String text) {
    }

    private final List<Macro> macros = new ArrayList<>();

    public static Macros shared() {
        return SHARED;
    }

    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    /** Text that can be sent: not empty, no line breaks or control characters, at most 256 characters. */
    public static boolean validText(String text) {
        if (text == null) return false;
        String t = text.trim();
        if (t.isEmpty() || t.length() > MAX_TEXT) return false;
        for (int i = 0; i < t.length(); i++) if (Character.isISOControl(t.charAt(i))) return false;
        return true;
    }

    public List<Macro> all() {
        return Collections.unmodifiableList(macros);
    }

    public int size() {
        return macros.size();
    }

    public Macro get(String name) {
        for (Macro m : macros) if (m.name.equalsIgnoreCase(name)) return m;
        return null;
    }

    /** Adds a macro or replaces the one with the same name. Returns false for a bad name or text, or a full list. */
    public boolean add(String name, int key, String text) {
        if (!validName(name) || !validText(text)) return false;
        Macro old = get(name);
        if (old == null && macros.size() >= MAX) return false;
        if (old != null) macros.remove(old);
        macros.add(new Macro(name, key < 0 ? -1 : key, text.trim()));
        return true;
    }

    public boolean remove(String name) {
        Macro m = get(name);
        return m != null && macros.remove(m);
    }

    public void clear() {
        macros.clear();
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray arr = new JsonArray();
        for (Macro m : macros) {
            JsonObject o = new JsonObject();
            o.addProperty("name", m.name);
            o.addProperty("key", m.key);
            o.addProperty("text", m.text);
            arr.add(o);
        }
        root.add("macros", arr);
        return root;
    }

    /** Replaces the list with the saved one. Returns how many entries were skipped as invalid. */
    public int fromJson(JsonObject root) {
        int skipped = 0;
        macros.clear();
        JsonElement arr = root.get("macros");
        if (arr == null || !arr.isJsonArray()) return 1;
        for (JsonElement e : arr.getAsJsonArray()) {
            try {
                JsonObject o = e.getAsJsonObject();
                if (!add(o.get("name").getAsString(), o.get("key").getAsInt(), o.get("text").getAsString())) skipped++;
            } catch (RuntimeException ex) {
                skipped++;
            }
        }
        return skipped;
    }

    public void save(Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, GSON.toJson(toJson()), StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Returns true if a file was read. A file that cannot be read is set aside as *.broken. */
    public boolean load(Path file) {
        if (!Files.isRegularFile(file)) return false;
        try {
            JsonElement e = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!e.isJsonObject()) throw new JsonParseException("not an object");
            fromJson(e.getAsJsonObject());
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
