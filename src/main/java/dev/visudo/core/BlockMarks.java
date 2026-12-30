package dev.visudo.core;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Belgilangan bloklar: joyi, nomi va rangi. JSON faylda saqlanadi; o'yin klasslari ishlatilmaydi. */
public final class BlockMarks {
    public static final int MAX_NAME = 32;
    private static final Gson GSON = new Gson();

    /** {@code world} - dunyo yoki server nomi, {@code color} - 0xRRGGBB. */
    public static final class Mark {
        public String world, dim, name;
        public int x, y, z, color;

        public Mark(String world, String dim, int x, int y, int z, String name, int color) {
            this.world = world;
            this.dim = dim;
            this.x = x;
            this.y = y;
            this.z = z;
            this.name = name;
            this.color = color;
        }
    }

    private final List<Mark> marks = new ArrayList<>();

    public List<Mark> all() {
        return marks;
    }

    public Mark at(String world, String dim, int x, int y, int z) {
        for (Mark m : marks) {
            if (m.x == x && m.y == y && m.z == z && m.world.equals(world) && m.dim.equals(dim)) return m;
        }
        return null;
    }

    public void save(Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Files.writeString(file, GSON.toJson(marks), StandardCharsets.UTF_8);
    }

    /** Fayl yo'q bo'lsa ro'yxat bo'sh qoladi; buzilgan yozuvlar tashlab ketiladi, buzilgan fayl .bak nusxada qoladi. */
    public void load(Path file) throws IOException {
        marks.clear();
        if (!Files.isRegularFile(file)) return;
        try {
            Mark[] read = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Mark[].class);
            if (read == null) return;
            for (Mark m : read) {
                if (m != null && m.world != null && m.dim != null && m.name != null) marks.add(m);
            }
        } catch (JsonParseException e) {
            Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            throw new IOException("belgilar fayli buzilgan", e);
        }
    }
}
