package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * Flies the boat you are steering: movement keys go where you look, jump goes up, the sprint key goes down (sneak
 * would get you out), no key hovers. For your own world; a server of your own needs allow-flight=true.
 */
public final class BoatFlyModule extends Module {
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Gorizontal tezlik (blok/tik).", 0.6, 0.05, 3.0));
    private final DoubleSetting vertical = add(new DoubleSetting("vertical", "Tepaga va pastga tezlik (blok/tik).", 0.3, 0.05, 2.0));
    private Entity boat;

    public BoatFlyModule() {
        super("boat-fly", "Qayiqda uchish. Faqat o'z dunyongiz va o'z serveringiz uchun.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        Entity v = p == null ? null : p.getVehicle();
        if (v == null || v.getControllingPassenger() != p || !isBoat(v)) {
            release();
            return;
        }
        if (boat != v) release();
        boat = v;
        v.setNoGravity(true);
        double forward = 0, left = 0, vy = 0;
        if (mc.screen == null) {
            forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
            left = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
            vy = (mc.options.keyJump.isDown() ? vertical.get() : 0) - (mc.options.keySprint.isDown() ? vertical.get() : 0);
        }
        double yaw = Math.toRadians(p.getYRot());
        double mx = -Math.sin(yaw) * forward + Math.cos(yaw) * left;
        double mz = Math.cos(yaw) * forward + Math.sin(yaw) * left;
        double len = Math.sqrt(mx * mx + mz * mz);
        if (len > 1) {
            mx /= len;
            mz /= len;
        }
        v.setYRot(p.getYRot());
        v.setDeltaMovement(new Vec3(mx * speed.get(), vy, mz * speed.get()));
    }

    private static boolean isBoat(Entity e) {
        String id = e.getType().getDescriptionId();
        return id.endsWith("boat") || id.endsWith("raft");
    }

    private void release() {
        if (boat != null) boat.setNoGravity(false);
        boat = null;
    }

    @Override
    protected void onDisable() {
        release();
    }
}
