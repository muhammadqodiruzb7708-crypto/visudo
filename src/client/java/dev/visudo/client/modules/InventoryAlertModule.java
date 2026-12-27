package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Says once when the number of free inventory slots drops to the set level. */
public final class InventoryAlertModule extends Module {
    private final IntSetting slots = add(new IntSetting("slots", "Bo'sh joy shuncha qolganda ogohlantiradi.", 3, 0, 10));
    private boolean warned;

    public InventoryAlertModule() {
        super("inventory-alert", "Inventar to'lay deganda ogohlantiradi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        int free = 0;
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getItem(i).isEmpty()) free++;
        }
        if (free > slots.get()) warned = false;
        else if (!warned) {
            p.displayClientMessage(Component.literal("Inventarda " + free + " ta bo'sh joy qoldi"), true);
            warned = true;
        }
    }
}
