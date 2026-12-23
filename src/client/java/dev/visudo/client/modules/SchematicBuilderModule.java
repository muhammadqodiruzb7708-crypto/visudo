package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.Schematic;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

/**
 * config/visudo/build.schem faylidagi qurilishni quradi. Modul yoqilgan joy sxemaning burchagi bo'ladi (2 blok narida).
 * Faqat hotbardagi oddiy to'liq bloklar qo'yiladi; yo'nalish (axis, facing) saqlanmaydi.
 */
public final class SchematicBuilderModule extends Module {
    private final Place.Hand hand = new Place.Hand();
    private Schematic schematic;
    private BlockPos origin;
    private boolean tried;
    private int wait, marks;

    public SchematicBuilderModule() {
        super("schematic-builder", "config/visudo/build.schem faylini quradi.", Category.WORLD);
    }

    private static void say(LocalPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), false);
    }

    private void load(LocalPlayer p) {
        tried = true;
        Path file = FabricLoader.getInstance().getConfigDir().resolve("visudo").resolve("build.schem");
        try (InputStream in = Files.newInputStream(file)) {
            schematic = Schematic.read(in);
            origin = p.blockPosition().offset(2, 0, 2);
            say(p, "Sxema yuklandi: " + schematic.width + "x" + schematic.height + "x" + schematic.length + ", " + schematic.buildOrder().size() + " blok");
        } catch (IOException | RuntimeException e) {
            say(p, "Sxema o'qilmadi (" + file + "): " + e.getMessage());
        }
    }

    private static String itemName(String state) {
        int from = state.indexOf(':') + 1, to = state.indexOf('[');
        return state.substring(from, to < 0 ? state.length() : to);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (!tried) load(p);
        if (schematic == null || wait-- > 0) return;
        wait = 4;
        boolean mark = ++marks % 3 == 0;
        int layer = -1, shown = 0;
        for (Schematic.Block b : schematic.buildOrder()) {
            BlockPos at = origin.offset(b.x(), b.y(), b.z());
            if (!Place.canReplace(mc.level, at)) continue;
            if (layer < 0) layer = b.y();
            if (b.y() != layer) break; // pastki qatlam tugamaguncha yuqorisiga o'tilmaydi
            if (mark && shown++ < 64) {
                mc.level.addParticle(ParticleTypes.END_ROD, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 0, 0, 0);
            }
            if (!Place.possible(mc, at)) continue;
            int slot = Place.findSlot(p, List.of(itemName(b.state())), false);
            if (slot < 0) continue;
            hand.select(p, slot);
            if (Place.place(mc, at)) return;
        }
        hand.restore(p);
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
        schematic = null;
        tried = false;
    }
}
