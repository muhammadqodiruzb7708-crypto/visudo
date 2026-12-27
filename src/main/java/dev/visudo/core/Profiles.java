package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Saqlangan to'plamlar: qaysi modullar yoqilgani, hamma sozlama va dizayn. Bittasi bosilsa, o'yin o'sha holatga o'tadi.
 * Har biri alohida fayl, shuning uchun do'stga yuborsa ham bo'ladi.
 */
public final class Profiles {
    public record Info(String name, int on, String theme) {
    }

    public static final int MAX = 12;
    private static volatile Path dir;
    private static List<Info> cache;

    private Profiles() {
    }

    public static synchronized void directory(Path folder) {
        dir = folder;
        cache = null;
    }

    private static Path file(String name) {
        return dir.resolve(name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "-") + ".json");
    }

    public static synchronized List<Info> list() {
        if (cache != null) return cache;
        List<Info> out = new ArrayList<>();
        if (dir != null && Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.list(dir)) {
                for (Path p : s.filter(f -> f.getFileName().toString().endsWith(".json")).sorted().toList()) {
                    JsonObject o = read(p);
                    if (o != null) out.add(info(p, o));
                }
            } catch (IOException e) {
                Notices.add("Profillar o'qilmadi", true);
            }
        }
        return cache = List.copyOf(out);
    }

    private static Info info(Path p, JsonObject o) {
        String file = p.getFileName().toString(), name = file.substring(0, file.length() - 5), theme = "";
        if (o.has("name") && o.get("name").isJsonPrimitive()) name = o.get("name").getAsString();
        int on = 0;
        JsonElement mods = o.get("modules");
        if (mods != null && mods.isJsonObject()) {
            for (var e : mods.getAsJsonObject().entrySet()) {
                if (!e.getValue().isJsonObject()) continue;
                JsonElement en = e.getValue().getAsJsonObject().get("enabled");
                if (en != null && en.isJsonPrimitive() && en.getAsBoolean()) on++;
            }
        }
        if (o.has("theme") && o.get("theme").isJsonPrimitive()) theme = o.get("theme").getAsString();
        return new Info(name, on, theme);
    }

    private static JsonObject read(Path p) {
        try {
            JsonElement e = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8));
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (IOException | JsonParseException e) {
            return null;
        }
    }

    /** Hozirgi holatni {@code name} nomi bilan saqlaydi (bor bo'lsa ustiga yozadi). */
    public static synchronized boolean save(String name, String theme) {
        if (dir == null || name.isBlank()) return false;
        boolean fresh = list().stream().noneMatch(i -> i.name().equalsIgnoreCase(name));
        if (fresh && list().size() >= MAX) {
            Notices.add("Ko'pi bilan " + MAX + " ta profil saqlanadi", true);
            return false;
        }
        JsonObject o = Config.toJson();
        o.addProperty("name", name);
        o.addProperty("theme", theme);
        try {
            Config.write(file(name), o);
        } catch (IOException e) {
            Notices.add("Profil saqlanmadi: " + e.getMessage(), true);
            return false;
        }
        cache = null;
        Notices.add("Profil saqlandi: " + name, false);
        return true;
    }

    public static synchronized boolean apply(String name) {
        JsonObject o = dir == null ? null : read(file(name));
        if (o == null) {
            Notices.add("Profil topilmadi: " + name, true);
            return false;
        }
        Config.apply(o, true);
        Modules.notifyChanged();
        Notices.add("Profil yoqildi: " + name, false);
        return true;
    }

    public static synchronized void delete(String name) {
        try {
            Files.deleteIfExists(file(name));
        } catch (IOException e) {
            Notices.add("Profil o'chirilmadi: " + e.getMessage(), true);
        }
        cache = null;
    }

    /** Band bo'lmagan navbatdagi nom. */
    public static String fresh(String wanted) {
        String name = wanted;
        for (int i = 2; ; i++) {
            String n = name;
            if (list().stream().noneMatch(x -> x.name().equalsIgnoreCase(n))) return name;
            name = wanted + " " + i;
        }
    }
}
