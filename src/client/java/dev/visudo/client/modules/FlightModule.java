package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Lets the player fly: movement keys steer horizontally, jump goes up, sneak goes down, and the player hovers
 * when no key is held. For your own world; a server of your own needs allow-flight=true.
 */
public final class FlightModule extends Module {
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Gorizontal tezlik (blok/tik).", 0.5, 0.05, 3.0));
    private final DoubleSetting vertical = add(new DoubleSetting("vertical", "Tepaga va pastga tezlik (blok/tik).", 0.4, 0.05, 2.0));

    public FlightModule() {
        super("flight", "Havoda uchish. Faqat o'z dunyongiz va o'z serveringiz uchun.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null) return;
        double forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
        double left = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
        double yaw = Math.toRadians(p.getYRot());
        double mx = -Math.sin(yaw) * forward + Math.cos(yaw) * left;
        double mz = Math.cos(yaw) * forward + Math.sin(yaw) * left;
        double len = Math.sqrt(mx * mx + mz * mz);
        if (len > 1) {
            mx /= len;
            mz /= len;
        }
        double vy = (mc.options.keyJump.isDown() ? vertical.get() : 0) - (mc.options.keyShift.isDown() ? vertical.get() : 0);
        p.setDeltaMovement(new Vec3(mx * speed.get(), vy, mz * speed.get()));
        p.resetFallDistance();
    }
}
