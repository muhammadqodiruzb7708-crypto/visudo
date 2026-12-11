package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Sneaks automatically at the edge of a block, so the player does not walk off it. */
public final class SafeWalkModule extends Module {
    private boolean pressed;

    public SafeWalkModule() {
        super("safe-walk", "Blok chetiga kelganda o'zi cho'kadi, pastga tushib ketmaysiz.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        boolean edge = false;
        if (p.onGround() && !p.getAbilities().flying) {
            Vec3 d = p.getDeltaMovement();
            edge = mc.level.noCollision(p, p.getBoundingBox().move(d.x * 2, -0.6, d.z * 2));
        }
        if (edge) {
            mc.options.keyShift.setDown(true);
            pressed = true;
        } else if (pressed) {
            mc.options.keyShift.setDown(false);
            pressed = false;
        }
    }

    @Override
    protected void onDisable() {
        if (pressed) Minecraft.getInstance().options.keyShift.setDown(false);
        pressed = false;
    }
}
