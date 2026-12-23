package dev.visudo.client.modules;

import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/** Gets an item into the hotbar from anywhere in the inventory, and puts things back afterwards. */
final class HotbarFetch {
    private int bagSlot = -1, hotbar = -1, previous = -1;

    /** Selects a wanted item, swapping it out of the bag if needed. False when there is none. */
    boolean take(Minecraft mc, Predicate<ItemStack> wanted) {
        LocalPlayer p = mc.player;
        int selected = p.getInventory().getSelectedSlot();
        for (int i = 0; i < 9; i++) {
            if (wanted.test(p.getInventory().getItem(i))) {
                select(p, i);
                return true;
            }
        }
        if (bagSlot >= 0 || !Inv.ready(mc)) return false;
        for (int slot = Inv.BAG_FIRST; slot < Inv.BAG_END; slot++) {
            if (!wanted.test(Inv.stack(p, slot))) continue;
            int to = selected;
            for (int i = 0; i < 9; i++) {
                if (p.getInventory().getItem(i).isEmpty()) {
                    to = i;
                    break;
                }
            }
            mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, slot, to, ClickType.SWAP, p);
            bagSlot = slot;
            hotbar = to;
            select(p, to);
            return true;
        }
        return false;
    }

    private void select(LocalPlayer p, int slot) {
        int now = p.getInventory().getSelectedSlot();
        if (slot == now) return;
        if (previous < 0) previous = now;
        p.getInventory().setSelectedSlot(slot);
    }

    /** Swaps the borrowed stack back into the bag and selects the old slot again. Safe to call every tick. */
    void restore(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) {
            bagSlot = -1;
            previous = -1;
            return;
        }
        if (bagSlot >= 0) {
            if (!Inv.ready(mc)) return; // try again next tick
            mc.gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, bagSlot, hotbar, ClickType.SWAP, p);
            bagSlot = -1;
        }
        if (previous >= 0) p.getInventory().setSelectedSlot(previous);
        previous = -1;
    }
}
