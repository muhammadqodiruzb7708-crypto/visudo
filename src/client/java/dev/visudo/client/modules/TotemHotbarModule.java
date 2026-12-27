package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Items;

/** Keeps one spare totem in an empty hotbar slot. */
public final class TotemHotbarModule extends Module {
    public TotemHotbarModule() {
        super("auto-totem-hotbar", "Hotbar'da zaxira totem saqlaydi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!Inv.ready(mc)) return;
        LocalPlayer p = mc.player;
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.TOTEM_OF_UNDYING)) return;
        }
        int empty = -1;
        for (int i = 0; i < 9 && empty < 0; i++) {
            if (p.getInventory().getItem(i).isEmpty()) empty = i;
        }
        if (empty < 0) return;
        for (int slot = Inv.BAG_FIRST; slot < Inv.BAG_END; slot++) {
            if (Inv.stack(p, slot).is(Items.TOTEM_OF_UNDYING)) {
                Inv.exchange(mc, slot, Inv.BAG_END + empty);
                return;
            }
        }
    }
}
