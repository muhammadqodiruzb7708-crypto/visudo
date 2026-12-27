package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Without a shield in hand, strafes out of the way of a mob's incoming projectile. Will not step off a ledge. */
public final class ArrowDodgeModule extends Module {
    private int ticks;
    private boolean right;

    public ArrowDodgeModule() {
        super("arrow-dodge", "Qalqon bo'lmasa, mob o'qidan yon tomonga qochadi.", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.screen != null) {
            release(mc);
            return;
        }
        if (ticks > 0) {
            if (--ticks == 0) release(mc);
            else (right ? mc.options.keyRight : mc.options.keyLeft).setDown(true);
            return;
        }
        if (p.getOffhandItem().is(Items.SHIELD) || p.getMainHandItem().is(Items.SHIELD) || !p.onGround()) return;
        Vec3 body = p.position().add(0, p.getBbHeight() / 2, 0);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Projectile pr) || !(pr.getOwner() instanceof Mob)) continue;
            Vec3 v = pr.getDeltaMovement();
            if (v.lengthSqr() < 0.25) continue;
            Vec3 rel = body.subtract(pr.position());
            double t = rel.dot(v) / v.lengthSqr();
            if (t <= 0 || t > 15) continue;
            Vec3 miss = rel.subtract(v.scale(t));
            if (Math.hypot(miss.x, miss.z) > 1.2 || Math.abs(miss.y) > 2) continue;
            double yaw = Math.toRadians(p.getYRot());
            Vec3 side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
            right = miss.dot(side) >= 0;
            if (!safe(p, side.scale(right ? 1 : -1))) right = !right;
            if (!safe(p, side.scale(right ? 1 : -1))) return;
            ticks = 8;
            (right ? mc.options.keyRight : mc.options.keyLeft).setDown(true);
            return;
        }
    }

    private static boolean safe(LocalPlayer p, Vec3 dir) {
        for (double d = 0.8; d <= 1.8; d += 1) {
            BlockPos floor = BlockPos.containing(p.getX() + dir.x * d, p.getY() - 0.5, p.getZ() + dir.z * d);
            if (p.level().getBlockState(floor).isAir() || !p.level().getFluidState(floor).isEmpty()) return false;
        }
        return true;
    }

    private void release(Minecraft mc) {
        ticks = 0;
        mc.options.keyRight.setDown(false);
        mc.options.keyLeft.setDown(false);
    }

    @Override
    protected void onDisable() {
        if (ticks > 0) release(Minecraft.getInstance());
    }
}
