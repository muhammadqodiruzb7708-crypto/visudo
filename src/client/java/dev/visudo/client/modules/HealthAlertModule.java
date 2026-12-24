package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** Warns above the hotbar when health or food is low. */
public final class HealthAlertModule extends Module {
    private final IntSetting health = add(new IntSetting("health", "Jon shu darajadan past bo'lsa ogohlantiradi (20 = to'la).", 8, 1, 19));
    private final IntSetting food = add(new IntSetting("food", "Ochlik shu darajadan past bo'lsa ogohlantiradi (20 = to'q).", 6, 1, 19));
    private int wait;

    public HealthAlertModule() {
        super("health-alert", "Jon yoki ochlik kamayganda ogohlantiradi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || wait-- > 0) return;
        wait = 40;
        if (p.getHealth() <= health.get()) {
            p.displayClientMessage(Component.literal("Diqqat: jon kam!"), true);
        } else if (p.getFoodData().getFoodLevel() <= food.get()) {
            p.displayClientMessage(Component.literal("Diqqat: ochlik kuchaydi, ovqat yeng"), true);
        }
    }
}
