package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;

/** During a long fall, looks down and empties a hotbar water bucket just above the ground. */
public final class AutoWaterModule extends Module {
    private int cooldown;

    public AutoWaterModule() {
        super("auto-water", "Yiqilayotganda suv quyib, zarardan saqlaydi (MLG).", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (cooldown > 0) cooldown--;
        if (p == null || mc.gameMode == null || mc.screen != null || cooldown > 0) return;
        if (p.onGround() || p.getAbilities().flying || p.isFallFlying() || p.fallDistance < 4) return;
        boolean near = false;
        for (int i = 1; i <= 4; i++) {
            if (!p.level().getBlockState(p.blockPosition().below(i)).isAir()) near = true;
        }
        if (!near) return;
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.WATER_BUCKET)) {
                p.getInventory().setSelectedSlot(i);
                p.setXRot(90);
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
                cooldown = 10;
                return;
            }
        }
    }
}
