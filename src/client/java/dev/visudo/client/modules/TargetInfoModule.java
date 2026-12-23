package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

/** Shows the health, armor and distance of the creature under the crosshair above the hotbar. */
public final class TargetInfoModule extends Module {
    public TargetInfoModule() {
        super("target-info", "Nishondagi raqibning joni, zirhi va masofasini ko'rsatadi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || !(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity t)) return;
        p.displayClientMessage(Component.literal(t.getName().getString() + "  jon " + Math.round(t.getHealth()) + "/"
            + Math.round(t.getMaxHealth()) + "  zirh " + t.getArmorValue() + "  " + Math.round(p.distanceTo(t) * 10) / 10.0 + " m"), true);
    }
}
