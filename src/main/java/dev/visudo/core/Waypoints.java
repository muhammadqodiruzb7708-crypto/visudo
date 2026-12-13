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

/** Named places the player wants to find again. Saved as JSON. Contains no game classes. */
public final class Waypoints {
    public static final int MAX = 100;
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_\\-]{1,24}");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Waypoints SHARED = new Waypoints();

    public record Point(String name, int x, int y, int z, String dim) {
    }

    private final List<Point> points = new ArrayList<>();

    /** The list the game uses. */
    public static Waypoints shared() {
        return SHARED;
    }

    public static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    public List<Point> all() {
        return Collections.unmodifiableList(points);
    }

    public int size() {
        return points.size();
    }

    public Point get(String name) {
        for (Point p : points) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    /** Adds a place, or moves the one with the same name. Returns false for a bad name or a full list. */
    public boolean add(String name, int x, int y, int z, String dim) {
        if (!validName(name) || dim == null || dim.isEmpty()) return false;
        Point old = get(name);
        if (old == null && points.size() >= MAX) return false;
        if (old != null) points.remove(old);
        points.add(new Point(name, x, y, z, dim));
        return true;
    }

    public boolean remove(String name) {
        Point p = get(name);
        return p != null && points.remove(p);
    }

    /** The places in one dimension, nearest first to (x, z). */
    public List<Point> inDimension(String dim, double x, double z) {
        List<Point> out = new ArrayList<>();
        for (Point p : points) if (p.dim.equals(dim)) out.add(p);
        out.sort((a, b) -> Double.compare(dist2(a, x, z), dist2(b, x, z)));
        return out;
    }

    private static double dist2(Point p, double x, double z) {
        double dx = p.x - x, dz = p.z - z;
        return dx * dx + dz * dz;
    }

    public void clear() {
        points.clear();
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonArray arr = new JsonArray();
        for (Point p : points) {
            JsonObject o = new JsonObject();
            o.addProperty("name", p.name);
            o.addProperty("x", p.x);
            o.addProperty("y", p.y);
            o.addProperty("z", p.z);
            o.addProperty("dim", p.dim);
            arr.add(o);
        }
        root.add("points", arr);
        return root;
    }

    /** Replaces the list with the saved one. Entries that are not valid are skipped; returns how many. */
    public int fromJson(JsonObject root) {
        int skipped = 0;
        points.clear();
        JsonElement arr = root.get("points");
        if (arr == null || !arr.isJsonArray()) return 1;
        for (JsonElement e : arr.getAsJsonArray()) {
            try {
                JsonObject o = e.getAsJsonObject();
                if (!add(o.get("name").getAsString(), o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt(), o.get("dim").getAsString())) skipped++;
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
