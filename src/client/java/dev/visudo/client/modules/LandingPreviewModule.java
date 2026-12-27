package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.PlayerPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;

/** Havoda bo'lganingizda qayerga tushishingizni PlayerPhysics bilan hisoblab, o'sha joyni belgilaydi. */
public final class LandingPreviewModule extends Module {
    private final PlayerPhysics.State state = new PlayerPhysics.State();
    private final BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();

    public LandingPreviewModule() {
        super("landing-preview", "Sakraganda yoki yiqilganda qayerga tushishingizni ko'rsatadi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || p.onGround() || p.getAbilities().flying || p.isPassenger() || p.isInWater()) return;
        Level level = mc.level;
        PlayerPhysics.Blocks blocks = (x, y, z) -> !level.getBlockState(cell.set(x, y, z)).getCollisionShape(level, cell).isEmpty();
        state.x = p.getX();
        state.y = p.getY();
        state.z = p.getZ();
        state.vx = p.getDeltaMovement().x;
        state.vy = p.getDeltaMovement().y;
        state.vz = p.getDeltaMovement().z;
        state.fall = p.fallDistance;
        state.onGround = false;
        double fallen = state.fall;
        for (int i = 0; i < 100 && !state.onGround; i++) {
            fallen = state.fall;
            PlayerPhysics.tick(state, blocks, 0, 0, p.getYRot(), false, false, 0.6);
        }
        if (!state.onGround) return;
        level.addParticle(ParticleTypes.END_ROD, state.x, state.y + 0.1, state.z, 0, 0, 0);
        if (fallen > 4) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("Baland joy: taxminan " + Math.round(fallen) + " blok yiqilish"), true);
        }
    }
}
