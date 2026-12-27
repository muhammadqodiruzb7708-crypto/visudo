package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

/** Keeps you on top of water; hold sneak to go under. For your own world; a server needs allow-flight=true. */
public final class WaterWalkModule extends Module {
    public WaterWalkModule() {
        super("water-walk", "Suv ustida yurish (Shift bosilsa sho'ng'iysiz).", Category.MOVEMENT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || p.isPassenger() || p.getAbilities().flying || mc.options.keyShift.isDown()) return;
        Vec3 v = p.getDeltaMovement();
        if (p.isInWater()) {
            p.setDeltaMovement(v.x, 0.11, v.z);
        } else if (v.y < 0 && p.level().getFluidState(BlockPos.containing(p.getX(), p.getY() - 0.1, p.getZ())).is(FluidTags.WATER)) {
            p.setDeltaMovement(v.x, 0, v.z);
            p.setOnGround(true);
            p.resetFallDistance();
        }
    }
}
