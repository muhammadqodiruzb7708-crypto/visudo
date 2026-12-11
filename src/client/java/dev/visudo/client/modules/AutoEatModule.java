package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Eats the best food from the hotbar when hunger falls to the set level, then goes back to the old slot. */
public final class AutoEatModule extends Module {
    private final IntSetting hunger = add(new IntSetting("hunger", "Ochlik shu darajaga tushganda yeydi (20 = to'q).", 14, 1, 19));
    private boolean eating;
    private int previousSlot;
    private int eatingTicks;

    public AutoEatModule() {
        super("auto-eat", "Ochlik tushganda hotbar'dagi ovqatni o'zi yeydi.", Category.PLAYER);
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
            boolean done = (eatingTicks > 3 && !p.isUsingItem()) || p.getFoodData().getFoodLevel() >= 20 || eatingTicks > 100;
            if (done) stop(mc);
            else mc.options.keyUse.setDown(true);
            return;
        }
        if (p.getFoodData().getFoodLevel() > hunger.get()) return;
        int slot = bestFood(p);
        if (slot < 0) return;
        previousSlot = p.getInventory().getSelectedSlot();
        p.getInventory().setSelectedSlot(slot);
        eating = true;
        eatingTicks = 0;
        mc.options.keyUse.setDown(true);
    }

    private void stop(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        if (mc.player != null) mc.player.getInventory().setSelectedSlot(previousSlot);
        eating = false;
    }

    private static int bestFood(LocalPlayer p) {
        int best = -1, bestValue = 0;
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.getInventory().getItem(i);
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food == null || avoid(stack)) continue;
            if (food.nutrition() > bestValue) {
                bestValue = food.nutrition();
                best = i;
            }
        }
        return best;
    }

    /** Food with bad side effects is never eaten automatically. */
    private static boolean avoid(ItemStack s) {
        return s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO)
            || s.is(Items.PUFFERFISH) || s.is(Items.CHORUS_FRUIT) || s.is(Items.SUSPICIOUS_STEW);
    }

    @Override
    protected void onDisable() {
        if (eating) stop(Minecraft.getInstance());
    }
}
