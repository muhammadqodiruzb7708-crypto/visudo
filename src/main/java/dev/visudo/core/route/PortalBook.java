package dev.visudo.core.route;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Ko'rilgan portallar ro'yxati; har dunyo uchun alohida JSON fayl. */
public final class PortalBook {
    /** Shundan yaqin ikkita yozuv bitta portal hisoblanadi. */
    private static final int SAME = 4;
    private static final int MAX = 500;
    private final List<Portal> portals = new ArrayList<>();

    private record Saved(List<Portal> portals) {
    }

    public List<Portal> all() {
        return List.copyOf(portals);
    }

    public void clear() {
        portals.clear();
    }

    /** Yangi portal bo'lsa qo'shadi va true qaytaradi. */
    public boolean add(Portal p) {
        for (Portal o : portals) {
            if (o.nether() == p.nether() && Math.abs(o.x() - p.x()) <= SAME && Math.abs(o.y() - p.y()) <= SAME
                && Math.abs(o.z() - p.z()) <= SAME) return false;
        }
        if (portals.size() >= MAX) portals.remove(0);
        portals.add(p);
        return true;
    }

    public void save(Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) Files.createDirectories(dir);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, new Gson().toJson(new Saved(portals)), StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** O'qilmaydigan fayl *.broken deb chetga olinadi. */
    public void load(Path file) throws IOException {
        portals.clear();
        if (!Files.isRegularFile(file)) return;
        try {
            Saved s = new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), Saved.class);
            if (s != null && s.portals() != null) for (Portal p : s.portals()) if (p != null) add(p);
        } catch (JsonParseException e) {
            Files.move(file, file.resolveSibling(file.getFileName() + ".broken"), StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
