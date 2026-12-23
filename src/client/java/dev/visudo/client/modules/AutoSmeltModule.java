package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** In an open furnace: takes the result, loads raw ore and adds coal or charcoal. */
public final class AutoSmeltModule extends Module {
    private int wait;

    public AutoSmeltModule() {
        super("auto-smelt", "Ochiq pechga ruda va ko'mir joylab, tayyorini oladi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.gameMode == null || !(p.containerMenu instanceof AbstractFurnaceMenu menu)) return;
        wait = 5;
        if (menu.getSlot(2).hasItem()) {
            move(mc, p, menu, 2);
            return;
        }
        boolean needOre = !menu.getSlot(0).hasItem(), needFuel = !menu.getSlot(1).hasItem();
        for (int i = 3; i < menu.slots.size(); i++) {
            ItemStack s = menu.getSlot(i).getItem();
            if (s.isEmpty()) continue;
            String id = Inv.path(s);
            boolean ore = id.startsWith("raw_") && !id.endsWith("_block");
            if (needOre && ore || needFuel && (s.is(Items.COAL) || s.is(Items.CHARCOAL))) {
                move(mc, p, menu, i);
                return;
            }
        }
    }

    private static void move(Minecraft mc, LocalPlayer p, AbstractContainerMenu menu, int slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, p);
    }
}
