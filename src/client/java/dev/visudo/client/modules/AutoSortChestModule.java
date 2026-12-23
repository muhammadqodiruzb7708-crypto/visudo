package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/** Sorts an open chest by item name, one swap at a time. Leaves chests holding bundles alone. */
public final class AutoSortChestModule extends Module {
    private int wait;

    public AutoSortChestModule() {
        super("auto-sort-chest", "Ochiq sandiqni nom bo'yicha tartiblaydi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.gameMode == null || !(p.containerMenu instanceof ChestMenu menu)) return;
        wait = 3;
        if (!menu.getCarried().isEmpty()) return;
        int size = menu.getRowCount() * 9;
        for (int i = 0; i < size; i++) {
            if (Inv.path(menu.getSlot(i).getItem()).endsWith("bundle")) return;
        }
        for (int i = 0; i < size; i++) {
            int best = i;
            for (int j = i + 1; j < size; j++) {
                if (key(menu.getSlot(j).getItem()).compareTo(key(menu.getSlot(best).getItem())) < 0) best = j;
            }
            if (best != i) {
                click(mc, p, menu, best);
                click(mc, p, menu, i);
                click(mc, p, menu, best);
                return;
            }
        }
    }

    private static String key(ItemStack s) {
        return s.isEmpty() ? "~" : Inv.path(s);
    }

    private static void click(Minecraft mc, LocalPlayer p, ChestMenu menu, int slot) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.PICKUP, p);
    }
}
