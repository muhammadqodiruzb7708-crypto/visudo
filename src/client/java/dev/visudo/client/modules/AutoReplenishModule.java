package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** Tops up a hotbar stack from your bag when it runs low (blocks, arrows, food...). */
public final class AutoReplenishModule extends Module {
    private final IntSetting below = add(new IntSetting("below", "Hotbar'dagi to'plam shu miqdorga yoki kamiga tushganda to'ldiradi.", 8, 1, 32));
    private final IntSetting delay = add(new IntSetting("delay", "Tekshiruvlar orasidagi tik (20 tik = 1 soniya).", 3, 1, 40));
    private int timer;

    public AutoReplenishModule() {
        super("auto-replenish", "Hotbar'dagi to'plam kamayganda inventardan to'ldiradi.", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        timer = 0;
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = delay.get();
        Minecraft mc = Minecraft.getInstance();
        if (!Inv.ready(mc)) return;
        LocalPlayer p = mc.player;
        for (int slot = Inv.HOTBAR_FIRST; slot < Inv.HOTBAR_END; slot++) {
            ItemStack st = Inv.stack(p, slot);
            if (st.isEmpty() || st.getMaxStackSize() <= 1 || st.getCount() >= st.getMaxStackSize() || st.getCount() > below.get()) continue;
            int best = -1, bestCount = 0;
            for (int i = Inv.BAG_FIRST; i < Inv.BAG_END; i++) {
                ItemStack src = Inv.stack(p, i);
                if (!src.isEmpty() && ItemStack.isSameItemSameComponents(st, src) && src.getCount() > bestCount) {
                    bestCount = src.getCount();
                    best = i;
                }
            }
            if (best < 0) continue;
            Inv.exchange(mc, best, slot);
            return; // one top-up per check
        }
    }
}
