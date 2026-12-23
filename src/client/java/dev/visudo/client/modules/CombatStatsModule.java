package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;

/** Counts hits and damage during a fight and reports them after ten quiet seconds. */
public final class CombatStatsModule extends Module {
    private LivingEntity target;
    private float targetHealth, health, dealt, taken;
    private int hits, idle, hurtTime;

    public CombatStatsModule() {
        super("combat-stats", "Jangdan keyin zarbalar va zarar statistikasini chiqaradi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) {
            reset();
            return;
        }
        idle++;
        if (health > 0 && p.getHealth() < health) {
            taken += health - p.getHealth();
            idle = 0;
        }
        health = p.getHealth();
        if (mc.options.keyAttack.isDown() && mc.hitResult instanceof EntityHitResult hit
                && hit.getEntity() instanceof LivingEntity t && t != target) {
            target = t;
            targetHealth = t.getHealth();
            hurtTime = t.hurtTime;
        }
        if (target != null) {
            if (target.hurtTime > hurtTime && idle >= 0) {
                hits++;
                idle = 0;
            }
            hurtTime = target.hurtTime;
            if (target.getHealth() < targetHealth) dealt += targetHealth - target.getHealth();
            targetHealth = target.getHealth();
        }
        if (idle >= 200) {
            if (hits > 0 || taken > 0) {
                p.displayClientMessage(Component.literal("Jang: zarbalar " + hits + ", berilgan zarar " + Math.round(dealt)
                    + ", olingan zarar " + Math.round(taken)), false);
            }
            reset();
        }
    }

    private void reset() {
        target = null;
        health = 0;
        dealt = 0;
        taken = 0;
        hits = 0;
        idle = 0;
    }

    @Override
    protected void onDisable() {
        reset();
    }
}
