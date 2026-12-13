package dev.visudo.client.modules;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/** Small helpers for modules that move items in your own inventory with ordinary clicks. */
final class Inv {
    /** Slot numbers in the player's own inventory menu: 5-8 armor (head to feet), 9-35 bag, 36-44 hotbar. */
    static final int ARMOR_FIRST = 5, BAG_FIRST = 9, BAG_END = 36, HOTBAR_FIRST = 36, HOTBAR_END = 45;

    private Inv() {
    }

    /** True when it is safe to click: in a world, no screen open, nothing held on the cursor, not eating or drawing. */
    static boolean ready(Minecraft mc) {
        LocalPlayer p = mc.player;
        return p != null && mc.gameMode != null && mc.screen == null && p.containerMenu == p.inventoryMenu
            && p.containerMenu.getCarried().isEmpty() && !p.isUsingItem();
    }

    static ItemStack stack(LocalPlayer p, int slot) {
        return p.inventoryMenu.getSlot(slot).getItem();
    }

    /** The item id without the "minecraft:" part, for example "iron_helmet". */
    static String path(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
    }

    /** Durability left, 0..1 (1 for items that do not wear out). */
    static double durability(ItemStack s) {
        if (!s.isDamageableItem() || s.getMaxDamage() <= 0) return 1.0;
        return 1.0 - (double) s.getDamageValue() / s.getMaxDamage();
    }

    static void click(Minecraft mc, int slot, ClickType type) {
        mc.gameMode.handleInventoryMouseClick(mc.player.inventoryMenu.containerId, slot, 0, type, mc.player);
    }

    /**
     * Pick up {@code a}, click on {@code b}, put what is left in the hand back on {@code a}. Depending on what is in the
     * two slots this swaps them, merges {@code a} onto {@code b}, or moves {@code a} into an empty {@code b}.
     */
    static void exchange(Minecraft mc, int a, int b) {
        click(mc, a, ClickType.PICKUP);
        click(mc, b, ClickType.PICKUP);
        click(mc, a, ClickType.PICKUP);
    }
}
