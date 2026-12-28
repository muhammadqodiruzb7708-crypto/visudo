package dev.visudo.client.modules;

import dev.visudo.client.gui.BlockMarkHud;
import dev.visudo.client.gui.BlockMarkScreen;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.BlockMarks;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Block marks with a name and a colour. Sneak + pick-block (middle click) on any block marks it and opens the list,
 * where marks are renamed, recoloured and deleted. The labels show through walls while the module is on.
 */
public final class BlockMarkModule extends Module {
    private static final BlockMarks MARKS = new BlockMarks();
    private static boolean loaded;
    private final BoolSetting ask = add(new BoolSetting("ask", "Belgilagandan keyin nom va rang oynasini ochadi.", true));
    private boolean wasDown;

    public BlockMarkModule() {
        super("block-mark", "Shift + o'rta tugma: blokni belgilash. Nom, rang va o'chirish - royxat tugmasida.", Category.WORLD);
        add(new ActionSetting("royxat", "Belgilar ro'yxati: nom, rang, o'chirish.",
            () -> Minecraft.getInstance().setScreen(new BlockMarkScreen())));
        BlockMarkHud.register();
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("visudo").resolve("block-marks.json");
    }

    public static BlockMarks marks() {
        if (!loaded) {
            loaded = true;
            try {
                MARKS.load(file());
            } catch (IOException e) {
                say("Belgilar o'qilmadi: " + e.getMessage());
            }
        }
        return MARKS;
    }

    public static void save() {
        try {
            MARKS.save(file());
        } catch (IOException e) {
            say("Belgilar saqlanmadi: " + e.getMessage());
        }
    }

    private static void say(String text) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) p.displayClientMessage(Component.literal(text), false);
    }

    /** The name the current world's marks are stored under. */
    public static String world() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCurrentServer() != null) return mc.getCurrentServer().ip;
        return mc.getSingleplayerServer() != null ? mc.getSingleplayerServer().getWorldData().getLevelName() : "";
    }

    public static String dimension() {
        return Dim.of(Minecraft.getInstance().level);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        boolean down = mc.screen == null && p.isShiftKeyDown() && mc.options.keyPickItem.isDown();
        if (down && !wasDown) mark(mc, p);
        wasDown = down;
    }

    private void mark(Minecraft mc, LocalPlayer p) {
        HitResult hit = p.pick(128, 1.0f, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos at = block.getBlockPos();
        BlockMarks.Mark m = marks().at(world(), dimension(), at.getX(), at.getY(), at.getZ());
        if (m == null) {
            String name = mc.level.getBlockState(at).getBlock().getName().getString();
            m = new BlockMarks.Mark(world(), dimension(), at.getX(), at.getY(), at.getZ(),
                name.substring(0, Math.min(name.length(), BlockMarks.MAX_NAME)), 0xFFC857);
            marks().all().add(m);
            save();
            say("Belgilandi: " + m.name + " (" + m.x + " " + m.y + " " + m.z + ")");
        }
        if (ask.get()) mc.setScreen(new BlockMarkScreen(m));
    }
}
