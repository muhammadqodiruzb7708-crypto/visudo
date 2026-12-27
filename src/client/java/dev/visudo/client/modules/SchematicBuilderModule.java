package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.Schematic;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * config/visudo/build.schem (u bo'lmasa build.litematic) faylidagi qurilishni quradi. Modul yoqilgan joy sxemaning burchagi bo'ladi (2 blok narida).
 * Faqat hotbardagi oddiy to'liq bloklar qo'yiladi; qolganlari o'tkazib yuboriladi. Yo'nalish saqlanmaydi.
 */
public final class SchematicBuilderModule extends Module {
    private final Place.Hand hand = new Place.Hand();
    private final List<Schematic.Block> plan = new ArrayList<>();
    private BlockPos origin;
    private boolean tried;
    private int wait, rounds;

    public SchematicBuilderModule() {
        super("schematic-builder", "config/visudo/build.schem yoki build.litematic faylini quradi.", Category.WORLD);
    }

    private static void say(LocalPlayer p, String text) {
        dev.visudo.client.Chat.info(text);
    }

    private static String itemName(String state) {
        int from = state.indexOf(':') + 1, to = state.indexOf('[');
        return state.substring(from, to < 0 ? state.length() : to);
    }

    private static Set<String> buildableNames() {
        Set<String> names = new HashSet<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack s = new ItemStack(item);
            if (Place.buildable(s)) names.add(Inv.path(s));
        }
        return names;
    }

    private void load(LocalPlayer p) {
        tried = true;
        Path dir = FabricLoader.getInstance().getConfigDir().resolve("visudo");
        Path file = dir.resolve("build.schem");
        if (!Files.exists(file) && Files.exists(dir.resolve("build.litematic"))) file = dir.resolve("build.litematic");
        try (InputStream in = Files.newInputStream(file)) {
            Schematic schematic = Schematic.read(in);
            origin = p.blockPosition().offset(2, 0, 2);
            Set<String> can = buildableNames();
            plan.clear();
            for (Schematic.Block b : schematic.buildOrder()) {
                if (can.contains(itemName(b.state()))) plan.add(b);
            }
            say(p, "Sxema yuklandi: " + schematic.width + "x" + schematic.height + "x" + schematic.length + ", qo'yiladi: "
                + plan.size() + " blok, o'tkazib yuboriladi: " + (schematic.buildOrder().size() - plan.size()));
        } catch (IOException | RuntimeException e) {
            say(p, "Sxema o'qilmadi (" + file + "): " + e.getMessage());
        }
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (!tried) load(p);
        if (plan.isEmpty() || wait-- > 0) return;
        wait = 4;
        boolean report = ++rounds % 10 == 0;
        boolean mark = rounds % 3 == 0;
        int layer = -1, shown = 0;
        Set<String> missing = new LinkedHashSet<>();
        for (Schematic.Block b : plan) {
            BlockPos at = origin.offset(b.x(), b.y(), b.z());
            if (!Place.canReplace(mc.level, at)) continue;
            if (layer < 0) layer = b.y();
            if (b.y() != layer) break; // pastki qatlam tugamaguncha yuqorisiga o'tilmaydi
            if (mark && shown++ < 64) {
                mc.level.addParticle(ParticleTypes.END_ROD, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 0, 0, 0);
            }
            String name = itemName(b.state());
            int slot = Place.findSlot(p, List.of(name), false);
            if (slot < 0) {
                missing.add(name);
                continue;
            }
            if (!Place.possible(mc, at)) continue;
            hand.select(p, slot);
            if (Place.place(mc, at)) return;
        }
        hand.restore(p);
        if (report && !missing.isEmpty()) {
            p.displayClientMessage(Component.literal("Hotbarda yo'q: " + String.join(", ", missing)), true);
        }
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
        plan.clear();
        tried = false;
    }
}
