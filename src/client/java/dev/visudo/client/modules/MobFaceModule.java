package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;

/** Turns toward a hostile mob that comes close from behind. */
public final class MobFaceModule extends Module {
    private int wait;

    public MobFaceModule() {
        super("auto-face", "Orqadan mob yaqinlashsa, o'sha tomonga buriladi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null || mc.screen != null) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Enemy) || !e.isAlive() || p.distanceTo(e) > 4 || !p.hasLineOfSight(e)) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(-(e.getX() - p.getX()), e.getZ() - p.getZ()));
            float turn = ((yaw - p.getYRot()) % 360 + 540) % 360 - 180;
            if (Math.abs(turn) > 100) {
                p.setYRot(p.getYRot() + turn);
                wait = 20;
                return;
            }
        }
    }
}
