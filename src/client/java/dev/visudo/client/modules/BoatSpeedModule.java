package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Makes the boat you are steering faster on water and on the ground while forward is held. Your own world or server. */
public final class BoatSpeedModule extends Module {
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Tezlik (blok/tik).", 0.6, 0.1, 2.0));

    public BoatSpeedModule() {
        super("boat-speed", "Qayiqni tezlashtiradi. Faqat o'z dunyongiz va o'z serveringiz uchun.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || !mc.options.keyUp.isDown()) return;
        Entity v = p.getVehicle();
        if (v == null || v.getControllingPassenger() != p) return;
        String id = v.getType().getDescriptionId();
        if (!id.endsWith("boat") && !id.endsWith("raft")) return;
        if (v.isNoGravity() || (!v.isInWater() && !v.onGround())) return; // no gravity: boat-fly is steering it
        double yaw = Math.toRadians(v.getYRot());
        v.setDeltaMovement(new Vec3(-Math.sin(yaw) * speed.get(), v.getDeltaMovement().y, Math.cos(yaw) * speed.get()));
    }
}
