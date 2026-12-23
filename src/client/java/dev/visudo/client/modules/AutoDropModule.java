package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Throws chosen junk out of the bag (not the hotbar), one stack at a time. Everything is off by default. */
public final class AutoDropModule extends Module {
    private final BoolSetting flesh = add(new BoolSetting("rotten-flesh", "Chirigan go'shtni tashlaydi.", false));
    private final BoolSetting dirt = add(new BoolSetting("dirt", "Tuproqni tashlaydi.", false));
    private final BoolSetting cobble = add(new BoolSetting("cobblestone", "Cobblestone'ni tashlaydi.", false));
    private int wait;

    public AutoDropModule() {
        super("auto-drop", "Tanlangan keraksiz narsalarni sumkadan tashlaydi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (wait-- > 0 || !Inv.ready(mc)) return;
        wait = 5;
        for (int slot = Inv.BAG_FIRST; slot < Inv.BAG_END; slot++) {
            if (junk(Inv.stack(mc.player, slot))) {
                mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, slot, 1, ClickType.THROW, mc.player);
                return;
            }
        }
    }

    private boolean junk(ItemStack s) {
        return flesh.get() && s.is(Items.ROTTEN_FLESH) || dirt.get() && s.is(Items.DIRT)
            || cobble.get() && s.is(Items.COBBLESTONE);
    }
}
