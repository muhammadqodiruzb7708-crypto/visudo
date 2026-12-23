package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

/** Throws a splash healing potion from the hotbar at the player's own feet when health is low. */
public final class AutoPotionModule extends Module {
    private final IntSetting health = add(new IntSetting("health", "Jon shu darajaga tushganda dori otadi (20 = to'la).", 10, 1, 19));
    private int wait;

    public AutoPotionModule() {
        super("auto-potion", "Jon kamayganda shifo dorisini (splash) otadi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.gameMode == null || mc.screen != null || p.isUsingItem() || p.getHealth() > health.get()) return;
        for (int i = 0; i < 9; i++) {
            if (healing(p.getInventory().getItem(i))) {
                int old = p.getInventory().getSelectedSlot();
                float pitch = p.getXRot();
                p.getInventory().setSelectedSlot(i);
                p.setXRot(90);
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                p.setXRot(pitch);
                p.getInventory().setSelectedSlot(old);
                wait = 20;
                return;
            }
        }
    }

    private static boolean healing(ItemStack s) {
        if (!s.is(Items.SPLASH_POTION)) return false;
        PotionContents c = s.get(DataComponents.POTION_CONTENTS);
        return c != null && (c.is(Potions.HEALING) || c.is(Potions.STRONG_HEALING));
    }
}
