package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Switches away from a hotbar tool that is about to break, so that it is not lost. */
public final class ToolSaverModule extends Module {
    private final IntSetting uses = add(new IntSetting("uses", "Shuncha ishlatish qolganda boshqa slotga o'tadi.", 10, 1, 100));

    public ToolSaverModule() {
        super("tool-saver", "Asbob sinishga yaqin bo'lsa, undan boshqa slotga o'tadi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || !worn(p.getInventory().getItem(p.getInventory().getSelectedSlot()))) return;
        for (int i = 0; i < 9; i++) {
            if (!worn(p.getInventory().getItem(i))) {
                p.getInventory().setSelectedSlot(i);
                p.displayClientMessage(Component.literal("Asbob sinay deyapti, almashtirildi"), true);
                return;
            }
        }
    }

    private boolean worn(ItemStack s) {
        return s.isDamageableItem() && s.getMaxDamage() - s.getDamageValue() <= uses.get();
    }
}
