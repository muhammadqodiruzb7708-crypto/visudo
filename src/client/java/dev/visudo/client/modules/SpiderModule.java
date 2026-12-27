package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/** Climbs a wall you walk into while forward is held. For your own world; a server needs allow-flight=true. */
public final class SpiderModule extends Module {
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Tirmashish tezligi (blok/tik).", 0.2, 0.1, 0.5));

    public SpiderModule() {
        super("spider", "Devorga tirmashib chiqadi.", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || p.isPassenger() || p.getAbilities().flying) return;
        if (!p.horizontalCollision || !mc.options.keyUp.isDown()) return;
        Vec3 v = p.getDeltaMovement();
        p.setDeltaMovement(v.x, speed.get(), v.z);
        p.resetFallDistance();
    }
}
