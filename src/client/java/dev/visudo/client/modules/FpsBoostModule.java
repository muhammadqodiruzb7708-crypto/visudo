package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Lowers a few video options to gain frames: view distance, particles and how far entities are drawn. It only lowers,
 * never raises. Your own values are written to visudo/fps-boost-originals.properties and put back when the module is
 * switched off, when the game closes, and on the next start if the game ended without doing so.
 */
public final class FpsBoostModule extends Module {
    private static final Logger LOG = LoggerFactory.getLogger("visudo");
    private final IntSetting renderDistance = add(new IntSetting("render-distance", "Ko'rinish masofasi shundan oshmaydi (chunk).", 6, 2, 16));
    private final BoolSetting particles = add(new BoolSetting("particles", "Zarrachalarni minimumga tushiradi.", true));
    private final BoolSetting entities = add(new BoolSetting("entities", "Jonzotlar ko'rinadigan masofani yarmiga tushiradi.", true));
    private int timer;

    public FpsBoostModule() {
        super("fps-boost", "FPS oshirish uchun ko'rinish masofasi va zarrachalarni kamaytiradi.", Category.RENDER);
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("fps-boost-originals.properties");
    }

    @Override
    protected void onEnable() {
        timer = 0;
        apply();
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = 40;
        apply();
    }

    @Override
    protected void onDisable() {
        restore();
    }

    /** Called when the game is closing, before the options are saved; the module stays switched on in the config. */
    public static void restoreOnExit() {
        Module m = dev.visudo.core.Modules.get("fps-boost");
        if (m != null && m.isEnabled()) restore();
    }

    private void apply() {
        Options o = Minecraft.getInstance().options;
        if (o == null) return;
        Path f = file();
        if (!Files.exists(f)) remember(o, f);
        if (o.renderDistance().get() > renderDistance.get()) o.renderDistance().set(renderDistance.get());
        if (particles.get()) lowestParticles(o);
        if (entities.get() && o.entityDistanceScaling().get() > 0.5) o.entityDistanceScaling().set(0.5);
    }

    /** The particle option is an enum (all, decreased, minimal); the last constant is "minimal". */
    private static void lowestParticles(Options o) {
        var option = o.particles();
        var now = option.get();
        var all = now.getDeclaringClass().getEnumConstants();
        var lowest = all[all.length - 1];
        if (now != lowest) option.set(lowest);
    }

    private static void setParticles(Options o, String name) {
        var option = o.particles();
        for (var c : option.get().getDeclaringClass().getEnumConstants()) {
            if (c.name().equals(name)) {
                option.set(c);
                return;
            }
        }
    }

    private static void remember(Options o, Path f) {
        Properties p = new Properties();
        p.setProperty("renderDistance", Integer.toString(o.renderDistance().get()));
        p.setProperty("particles", o.particles().get().name());
        p.setProperty("entityDistance", Double.toString(o.entityDistanceScaling().get()));
        try {
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                p.store(w, "visudo fps-boost: your values before the boost");
            }
        } catch (IOException e) {
            LOG.warn("Could not save the original video options", e);
        }
    }

    private static void restore() {
        Path f = file();
        Options o = Minecraft.getInstance().options;
        if (o == null || !Files.exists(f)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            p.load(r);
            if (p.getProperty("renderDistance") != null) o.renderDistance().set(Integer.parseInt(p.getProperty("renderDistance")));
            if (p.getProperty("particles") != null) setParticles(o, p.getProperty("particles"));
            if (p.getProperty("entityDistance") != null) o.entityDistanceScaling().set(Double.parseDouble(p.getProperty("entityDistance")));
            Files.deleteIfExists(f);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not restore the video options", e);
        }
    }
}
