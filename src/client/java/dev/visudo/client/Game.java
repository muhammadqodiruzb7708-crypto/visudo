package dev.visudo.client;

import dev.visudo.core.Safe;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The game side of the engine: log file, chat messages, clock. */
final class Game implements Safe.Host {
    static final Logger LOG = LoggerFactory.getLogger("visudo");
    private static final long MAX_LOG = 262144;

    private final Path dir = FabricLoader.getInstance().getGameDir().resolve("visudo");

    @Override
    public void say(String text) {
        Chat.info(text);
    }

    @Override
    public synchronized void log(String text, Throwable t) {
        LOG.error(text, t);
        try {
            Files.createDirectories(dir);
            Path f = dir.resolve("errors.log");
            if (Files.exists(f) && Files.size(f) > MAX_LOG) {
                Files.move(f, dir.resolve("errors.old.log"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            String line = "[" + LocalDateTime.now().withNano(0) + "] " + text + (t == null ? "" : ": " + t) + "\n";
            Files.writeString(f, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
        }
    }

    @Override
    public long now() {
        return System.currentTimeMillis();
    }
}
