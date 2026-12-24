package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.EntityHitResult;

/** Attacks the hostile mob under the crosshair each time the attack is fully charged. Never attacks players. */
public final class MobHitModule extends Module {
    public MobHitModule() {
        super("auto-hit", "Nishondagi dushman mobni o'zi uradi (o'yinchilarni emas).", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null || p.isUsingItem()) return;
        if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Enemy) || !hit.getEntity().isAlive()) return;
        if (p.getAttackStrengthScale(0) < 1) return;
        mc.gameMode.attack(p, hit.getEntity());
        p.swing(InteractionHand.MAIN_HAND);
    }
}
