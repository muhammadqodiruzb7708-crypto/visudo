package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;

/** Raises a held shield while a hostile mob is close or a mob's projectile is flying nearby. */
public final class MobShieldModule extends Module {
    private boolean raised;

    public MobShieldModule() {
        super("auto-shield", "Mob yaqinlashsa yoki o'q otsa qalqonni ko'taradi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        boolean danger = false;
        if (p != null && mc.level != null && mc.screen == null
                && (p.getOffhandItem().is(Items.SHIELD) || p.getMainHandItem().is(Items.SHIELD))) {
            for (Entity e : mc.level.entitiesForRendering()) {
                if (e instanceof Enemy && e.isAlive() && p.distanceTo(e) < 3.5) danger = true;
                if (e instanceof Projectile pr && pr.getOwner() instanceof Mob && pr.getDeltaMovement().lengthSqr() > 0.25
                        && p.distanceTo(e) < 12) danger = true;
            }
        }
        if (danger) {
            mc.options.keyUse.setDown(true);
            raised = true;
        } else if (raised) {
            mc.options.keyUse.setDown(false);
            raised = false;
        }
    }

    @Override
    protected void onDisable() {
        if (raised) Minecraft.getInstance().options.keyUse.setDown(false);
        raised = false;
    }
}
