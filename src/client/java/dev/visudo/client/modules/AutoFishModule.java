package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;

/** Reels in when the bobber is pulled down, then casts again. Hold the rod in the main hand. */
public final class AutoFishModule extends Module {
    private int wait;
    private boolean recast;

    public AutoFishModule() {
        super("auto-fish", "Baliqni o'zi tortib, qarmoqni qayta tashlaydi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null || !p.getMainHandItem().is(Items.FISHING_ROD)) {
            recast = false;
            return;
        }
        if (wait > 0) {
            wait--;
            return;
        }
        if (recast) {
            if (p.fishing == null) mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            recast = false;
            wait = 40;
        } else if (p.fishing != null && p.fishing.isInWater() && p.fishing.getDeltaMovement().y < -0.2) {
            mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            recast = true;
            wait = 15;
        }
    }

    @Override
    protected void onDisable() {
        recast = false;
        wait = 0;
    }
}
