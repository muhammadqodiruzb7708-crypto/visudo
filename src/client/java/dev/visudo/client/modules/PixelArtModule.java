package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.art.PixelArt;
import dev.visudo.core.schem.Schematic;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/**
 * Yoqilganda {@code visudo/pixelart/} papkasidagi eng yangi PNG rasmni o'qib, oldingizda yer gilami qilib
 * {@code auto-builder} orqali quradi. Qismli rejimda rasm oxirgi qism qurilgach {@code done/} ga ko'chiriladi; modul har safar o'zi o'chadi.
 * Rang palitrasi concrete bloklaridan; shaffof piksel qo'yilmaydi.
 */
public final class PixelArtModule extends Module {
    private static final int AHEAD = 3;

    private final IntSetting size = add(new IntSetting("size", "Rasmning eng katta tomoni (blok, kichraytiriladi, eng ko'pi 256).", 64, 4, 256));
    private final IntSetting tile = add(new IntSetting("tile", "Qismning tomoni (blok). 0 = butun rasm; katta rasmni qismlarga bo'lib quradi.", 0, 0, 256));
    private final IntSetting part = add(new IntSetting("part", "Qaysi qism quriladi (0 dan boshlab, qatorma-qator).", 0, 0, 4096));
    private BlockPos origin;
    private boolean wantStart;

    public PixelArtModule() {
        super("pixel-art", "visudo/pixelart papkasidagi PNG rasmni yer gilami qilib o'zi quradi (auto-builder orqali).", Category.WORLD);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    /** Oxirgi qurilgan gilamning oyoq nuqtasi (x = ustun, z = qator), hali qurilmagan bo'lsa null. */
    public BlockPos origin() {
        return origin;
    }

    private static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("pixelart");
    }

    @Override
    protected void onEnable() {
        wantStart = true;
    }

    @Override
    protected void onDisable() {
        wantStart = false;
    }

    private static Path newest(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return null;
        try (Stream<Path> files = Files.list(dir)) {
            List<Path> pngs = files.filter(f -> Files.isRegularFile(f) && f.getFileName().toString().toLowerCase().endsWith(".png")).toList();
            return pngs.stream().max(Comparator.comparingLong(f -> f.toFile().lastModified())).orElse(null);
        }
    }

    @Override
    protected void onTick() {
        if (!wantStart) return;
        wantStart = false;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) {
            Modules.setEnabled(this, false);
            return;
        }
        Path dir = folder();
        try {
            Path file = newest(dir);
            if (file == null) {
                Chat.info("visudo/pixelart/ papkasida PNG yo'q");
                Modules.setEnabled(this, false);
                return;
            }
            BufferedImage img = ImageIO.read(file.toFile());
            if (img == null) {
                Chat.info("rasm o'qilmadi: " + file.getFileName());
                Modules.setEnabled(this, false);
                return;
            }
            int w = img.getWidth(), h = img.getHeight();
            int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
            List<Schematic.Cell> all = PixelArt.cells(argb, w, h, size.get());
            if (all.isEmpty()) {
                Chat.info("rasmda qo'yiladigan piksel yo'q");
                Modules.setEnabled(this, false);
                return;
            }
            int[] g = PixelArt.grid(w, h, size.get());
            int t = tile.get();
            int nx = t <= 0 ? 1 : (g[0] + t - 1) / t, ny = t <= 0 ? 1 : (g[1] + t - 1) / t;
            if (part.get() >= nx * ny) {
                Chat.info("rasm " + g[0] + "×" + g[1] + " blok, " + nx * ny + " ta qism bor (part 0 dan " + (nx * ny - 1) + " gacha)");
                Modules.setEnabled(this, false);
                return;
            }
            List<Schematic.Cell> cells = PixelArt.part(all, t, nx, part.get());
            if (cells.isEmpty()) {
                Chat.info("bu qismda blok yo'q");
                Modules.setEnabled(this, false);
                return;
            }
            Chat.info("rasm " + g[0] + "×" + g[1] + " blok, " + (nx * ny) + " ta qism; hozir " + part.get() + "-qism (" + cells.size() + " blok)");
            double yaw = Math.toRadians(p.getYRot());
            BlockPos at = BlockPos.containing(p.getX() - Math.sin(yaw) * AHEAD, p.getY(), p.getZ() + Math.cos(yaw) * AHEAD);
            AutoBuilderModule builder = (AutoBuilderModule) Modules.get("auto-builder");
            if (builder == null || !builder.start(new Schematic(cells), at)) {
                Chat.info("qurish boshlanmadi (hotbarda materiallar bormi?)");
                Modules.setEnabled(this, false);
                return;
            }
            origin = at;
            // the picture stays until its last part is built, so every part can be built from the same file
            if (t <= 0 || part.get() == nx * ny - 1) {
                Path done = dir.resolve("done");
                Files.createDirectories(done);
                Files.move(file, done.resolve(file.getFileName()), StandardCopyOption.REPLACE_EXISTING);
            }
            Chat.info("gilam qurilmoqda: " + cells.size() + " ta blok (yo'l o'zi topiladi)");
        } catch (IOException e) {
            Chat.info("rasmni o'qishda xato: " + e.getMessage());
        } finally {
            Modules.setEnabled(this, false);
        }
    }
}
