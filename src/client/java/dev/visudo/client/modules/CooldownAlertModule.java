package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Says when the ender pearl cooldown is over. */
public final class CooldownAlertModule extends Module {
    private boolean cooling;

    public CooldownAlertModule() {
        super("cooldown-alert", "Ender pearl qayta tayyor bo'lganda xabar beradi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) {
            cooling = false;
            return;
        }
        boolean now = p.getCooldowns().isOnCooldown(new ItemStack(Items.ENDER_PEARL));
        if (cooling && !now) p.displayClientMessage(Component.literal("Ender pearl tayyor"), true);
        cooling = now;
    }
}
