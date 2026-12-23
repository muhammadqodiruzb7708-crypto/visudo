package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.Items;

/** Puts a totem from the inventory into the off hand whenever the off hand has none. */
public final class AutoTotemModule extends Module {
    private static final int OFFHAND = 45;

    public AutoTotemModule() {
        super("auto-totem", "Offhand'da totem bo'lmasa, inventardan qo'yadi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!Inv.ready(mc)) return;
        LocalPlayer p = mc.player;
        if (Inv.stack(p, OFFHAND).is(Items.TOTEM_OF_UNDYING)) return;
        for (int slot = Inv.BAG_FIRST; slot < Inv.HOTBAR_END; slot++) {
            if (Inv.stack(p, slot).is(Items.TOTEM_OF_UNDYING)) {
                Inv.exchange(mc, slot, OFFHAND);
                return;
            }
        }
    }
}
