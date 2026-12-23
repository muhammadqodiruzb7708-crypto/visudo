package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/** With an empty main hand, gets on a horse or boat within reach. Waits after dismounting. */
public final class AutoMountModule extends Module {
    private int wait;

    public AutoMountModule() {
        super("auto-mount", "Qo'l bo'sh bo'lsa, yaqindagi ot yoki qayiqqa minadi.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (p.isPassenger()) {
            wait = 100;
            return;
        }
        if (wait-- > 0 || !p.getMainHandItem().isEmpty() || p.isShiftKeyDown()) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            boolean ride = e.getType() == EntityType.HORSE || e.getType().getDescriptionId().endsWith("boat");
            if (ride && p.distanceTo(e) <= 3 && p.hasLineOfSight(e)) {
                mc.gameMode.interact(p, e, InteractionHand.MAIN_HAND);
                wait = 20;
                return;
            }
        }
    }
}
