package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/** Warns above the hotbar when a worn armor piece is close to breaking. */
public final class ArmorAlertModule extends Module {
    private final IntSetting percent = add(new IntSetting("percent", "Mustahkamlik shu foizdan past bo'lsa ogohlantiradi.", 15, 1, 50));
    private int wait;

    public ArmorAlertModule() {
        super("armor-alert", "Zirh sinishga yaqin bo'lsa ogohlantiradi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || wait-- > 0) return;
        wait = 40;
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack s = p.getItemBySlot(slot);
            if (!s.isEmpty() && Inv.durability(s) * 100 < percent.get()) {
                p.displayClientMessage(Component.literal("Zirh sinay deyapti: " + Inv.path(s)), true);
                return;
            }
        }
    }
}
