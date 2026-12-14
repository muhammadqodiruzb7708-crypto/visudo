package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Placement;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Lays a block under your feet as you walk, so you can bridge over gaps. Uses a block from the hotbar the same way a
 * right click does (it clicks on a block next to the empty cell, so it needs one within reach), at most one per
 * delay. It looks one step ahead of where you are heading.
 */
public final class ScaffoldModule extends Module {
    private final IntSetting delay = add(new IntSetting("delay", "Bloklar orasidagi tik (0 = har tikda).", 0, 0, 10));
    private final BoolSetting tower = add(new BoolSetting("tower", "Sakraganda ham oyog'i ostiga blok qo'yadi (ko'tarilish uchun).", true));
    private final BoolSetting any = add(new BoolSetting("any-block", "Maxsus blok bo'lmasa, hotbardagi har qanday oddiy blokni ishlatadi.", true));
    private final Place.Hand hand = new Place.Hand();
    private int cooldown, idle;
    private int placed;

    public ScaffoldModule() {
        super("scaffold", "Yurganda oyog'i ostiga blok qo'yadi (ko'prik).", Category.MOVEMENT);
    }

    /** How many blocks were put down since the module was switched on. */
    public int placed() {
        return placed;
    }

    @Override
    protected void onEnable() {
        cooldown = idle = placed = 0;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || p.isUsingItem()) return;
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        Vec3 v = p.getDeltaMovement();
        List<int[]> cells = Placement.below(p.getX(), p.getY(), p.getZ(), v.x, v.z, 2.0);
        if (!tower.get() && !p.onGround()) cells = List.of();
        for (int[] c : cells) {
            BlockPos pos = new BlockPos(c[0], c[1], c[2]);
            if (!Place.canReplace(mc.level, pos)) continue;
            int slot = Place.findSlot(p, List.of("cobblestone", "stone", "dirt", "oak_planks"), any.get());
            if (slot < 0) return;
            if (!Place.possible(mc, pos)) continue;
            hand.select(p, slot);
            if (Place.place(mc, pos)) {
                placed++;
                idle = 0;
                cooldown = delay.get();
                return;
            }
        }
        if (++idle > 20) hand.restore(p); // nothing to do for a second: the normal hand slot comes back
    }
}
