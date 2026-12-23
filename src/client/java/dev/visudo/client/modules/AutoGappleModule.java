package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Eats a golden apple from the hotbar when health falls to the set level, then goes back to the old slot. */
public final class AutoGappleModule extends Module {
    private final IntSetting health = add(new IntSetting("health", "Jon shu darajaga tushganda oltin olma yeydi (20 = to'la).", 10, 1, 19));
    private boolean eating;
    private int previousSlot;
    private int eatingTicks;

    public AutoGappleModule() {
        super("auto-gapple", "Jon kamayganda oltin olma yeydi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null) {
            if (eating) stop(mc);
            return;
        }
        if (eating) {
            eatingTicks++;
            if ((eatingTicks > 3 && !p.isUsingItem()) || eatingTicks > 40) stop(mc);
            else mc.options.keyUse.setDown(true);
            return;
        }
        if (p.getHealth() > health.get() || p.isUsingItem()) return;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                previousSlot = p.getInventory().getSelectedSlot();
                p.getInventory().setSelectedSlot(i);
                eating = true;
                eatingTicks = 0;
                mc.options.keyUse.setDown(true);
                return;
            }
        }
    }

    private void stop(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        if (mc.player != null) mc.player.getInventory().setSelectedSlot(previousSlot);
        eating = false;
    }

    @Override
    protected void onDisable() {
        if (eating) stop(Minecraft.getInstance());
    }
}
