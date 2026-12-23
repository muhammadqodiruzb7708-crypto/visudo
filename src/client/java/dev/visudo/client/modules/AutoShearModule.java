package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.item.Items;

/** With shears in the main hand, shears ready sheep within reach. */
public final class AutoShearModule extends Module {
    private int wait;

    public AutoShearModule() {
        super("auto-shear", "Qo'lda qaychi bo'lsa, yaqindagi qo'ylarni qirqadi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (!p.getMainHandItem().is(Items.SHEARS)) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.getType() == EntityType.SHEEP && e instanceof Shearable s && s.readyForShearing()
                    && p.distanceTo(e) <= 3 && p.hasLineOfSight(e)) {
                mc.gameMode.interact(p, e, InteractionHand.MAIN_HAND);
                wait = 10;
                return;
            }
        }
    }
}
