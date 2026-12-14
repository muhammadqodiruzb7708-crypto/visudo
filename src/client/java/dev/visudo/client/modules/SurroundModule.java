package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Placement;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;

/**
 * Walls you in: puts a block on each of the four sides of your feet (obsidian first) and puts back any that is
 * broken. Stand still while it works; it does nothing while you are in the air.
 */
public final class SurroundModule extends Module {
    private static final List<String> BEST = List.of("obsidian", "crying_obsidian", "netherite_block", "cobblestone", "stone");
    private final IntSetting perTick = add(new IntSetting("per-tick", "Bir tikda nechta blok qo'yadi.", 1, 1, 4));
    private final BoolSetting any = add(new BoolSetting("any-block", "Yaxshi blok bo'lmasa, hotbardagi har qanday oddiy blokni ishlatadi.", true));
    private final Place.Hand hand = new Place.Hand();
    private boolean warned;

    public SurroundModule() {
        super("surround", "Atrofingizga (4 tomonga) blok qo'yib to'siq quradi.", Category.COMBAT);
    }

    /** How many of the four side cells hold a block right now (for tests). */
    public int walls() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return 0;
        int n = 0;
        for (int[] c : Placement.ring(p.getBlockX(), p.getBlockY(), p.getBlockZ())) {
            if (!Place.canReplace(mc.level, new BlockPos(c[0], c[1], c[2]))) n++;
        }
        return n;
    }

    @Override
    protected void onEnable() {
        warned = false;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || p.isUsingItem() || !p.onGround()) return;
        int done = 0;
        boolean missing = false;
        for (int[] c : Placement.ring(p.getBlockX(), p.getBlockY(), p.getBlockZ())) {
            if (done >= perTick.get()) break;
            BlockPos pos = new BlockPos(c[0], c[1], c[2]);
            if (!Place.canReplace(mc.level, pos)) continue;
            missing = true;
            int slot = Place.findSlot(p, BEST, any.get());
            if (slot < 0) {
                if (!warned) {
                    warned = true;
                    Chat.info("Hotbarda blok yo'q (obsidian yoki boshqa oddiy blok kerak).");
                }
                return;
            }
            if (!Place.possible(mc, pos)) continue;
            hand.select(p, slot);
            if (Place.place(mc, pos)) {
                done++;
            }
        }
        if (!missing) hand.restore(p); // all four are there: the normal hand slot comes back
    }
}
