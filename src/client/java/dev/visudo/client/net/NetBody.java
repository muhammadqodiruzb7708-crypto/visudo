package dev.visudo.client.net;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Tarmoq botining tanasi: oddiy o'yinchining yurish, sakrash, suzish va to'qnashuv qoidalari. Tezlik oshirilmaydi. */
final class NetBody {
    static final double WIDTH = 0.6, TALL = 1.8, EYE = 1.62, STEP = 0.6;
    double x, y, z, vx, vy, vz;
    float yaw, pitch;
    boolean onGround, bumped, inWater, climbing;
    // boshqaruv: shu tickda bosilgan tugmalar
    double forward;
    boolean jump, sprint;

    AABB box() {
        return new AABB(x - WIDTH / 2, y, z - WIDTH / 2, x + WIDTH / 2, y + TALL, z + WIDTH / 2);
    }

    Vec3 eye() {
        return new Vec3(x, y + EYE, z);
    }

    Vec3 pos() {
        return new Vec3(x, y, z);
    }

    void look(double tx, double ty, double tz) {
        double dx = tx - x, dy = ty - (y + EYE), dz = tz - z;
        yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
        pitch = Mth.clamp((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))), -90, 90);
    }

    void tick(NetWorld w) {
        BlockPos feet = BlockPos.containing(x, y, z);
        BlockState in = w.getBlockState(feet);
        inWater = in.getFluidState().is(FluidTags.WATER) || w.getFluidState(BlockPos.containing(x, y + 0.4, z)).is(FluidTags.WATER);
        climbing = in.is(BlockTags.CLIMBABLE);
        double slip = onGround ? w.getBlockState(BlockPos.containing(x, y - 0.5, z)).getBlock().getFriction() : 1;
        if (jump) {
            if (inWater) {
                vy += 0.04;
            } else if (onGround) {
                vy = Math.max(vy, 0.42);
                if (sprint && forward > 0) {
                    vx -= Math.sin(Math.toRadians(yaw)) * 0.2;
                    vz += Math.cos(Math.toRadians(yaw)) * 0.2;
                }
            }
        }
        double accel = inWater ? 0.02 : onGround ? (sprint ? 0.13 : 0.1) * 0.21600002 / (slip * slip * slip) : sprint ? 0.026 : 0.02;
        double f = forward * 0.98;
        vx -= Math.sin(Math.toRadians(yaw)) * f * accel;
        vz += Math.cos(Math.toRadians(yaw)) * f * accel;
        if (climbing) {
            vx = Mth.clamp(vx, -0.15, 0.15);
            vz = Mth.clamp(vz, -0.15, 0.15);
            vy = Math.max(vy, -0.15);
        }
        move(w);
        if (climbing && (bumped || jump)) vy = 0.2;
        if (inWater) {
            vx *= 0.8;
            vz *= 0.8;
            vy = vy * 0.8 - 0.005;
            if (bumped && forward > 0 && free(w, 0, 0.6, 0)) vy = 0.3; // qirg'oqqa chiqish
        } else {
            double drag = slip * 0.91;
            vx *= drag;
            vz *= drag;
            vy = (vy - 0.08) * 0.98;
        }
        if (Math.abs(vx) < 0.003) vx = 0;
        if (Math.abs(vz) < 0.003) vz = 0;
    }

    private boolean free(NetWorld w, double dx, double dy, double dz) {
        return shapes(w, box().move(dx, dy, dz)).isEmpty();
    }

    private void move(NetWorld w) {
        Vec3 want = new Vec3(vx, vy, vz), got = collide(w, box(), want);
        boolean hx = got.x != want.x, hz = got.z != want.z, landed = want.y < 0 && got.y != want.y;
        if ((hx || hz) && (onGround || landed)) { // yarim blok va zinapoyaga qadam
            Vec3 up = collide(w, box(), new Vec3(0, STEP, 0));
            Vec3 over = collide(w, box().move(up), new Vec3(want.x, 0, want.z));
            if (over.x * over.x + over.z * over.z > got.x * got.x + got.z * got.z + 1e-7) {
                Vec3 down = collide(w, box().move(up).move(over), new Vec3(0, -up.y + (landed ? 0 : Math.min(0, want.y)), 0));
                got = new Vec3(over.x, up.y + down.y, over.z);
                hx = got.x != want.x;
                hz = got.z != want.z;
                landed = true;
            }
        }
        x += got.x;
        y += got.y;
        z += got.z;
        bumped = hx || hz;
        boolean head = want.y > 0 && got.y < want.y;
        onGround = landed;
        if (hx) vx = 0;
        if (hz) vz = 0;
        if (landed || head) vy = 0;
    }

    private static List<VoxelShape> shapes(NetWorld w, AABB area) {
        List<VoxelShape> out = new ArrayList<>();
        AABB a = area.deflate(1e-7);
        for (BlockPos p : BlockPos.betweenClosed(Mth.floor(a.minX), Mth.floor(a.minY) - 1, Mth.floor(a.minZ), Mth.floor(a.maxX), Mth.floor(a.maxY), Mth.floor(a.maxZ))) {
            VoxelShape s = w.getBlockState(p).getCollisionShape(w, p);
            if (!s.isEmpty() && s.bounds().move(p).intersects(a)) out.add(s.move(p.getX(), p.getY(), p.getZ()));
        }
        return out;
    }

    private static Vec3 collide(NetWorld w, AABB box, Vec3 v) {
        if (v.lengthSqr() == 0) return v;
        List<VoxelShape> shapes = shapes(w, box.expandTowards(v).inflate(1e-3));
        if (shapes.isEmpty()) return v;
        double dy = v.y == 0 ? 0 : Shapes.collide(Direction.Axis.Y, box, shapes, v.y);
        box = box.move(0, dy, 0);
        boolean zFirst = Math.abs(v.x) < Math.abs(v.z);
        double dx = 0, dz = 0;
        if (zFirst && v.z != 0) {
            dz = Shapes.collide(Direction.Axis.Z, box, shapes, v.z);
            box = box.move(0, 0, dz);
        }
        if (v.x != 0) {
            dx = Shapes.collide(Direction.Axis.X, box, shapes, v.x);
            box = box.move(dx, 0, 0);
        }
        if (!zFirst && v.z != 0) dz = Shapes.collide(Direction.Axis.Z, box, shapes, v.z);
        return new Vec3(dx, dy, dz);
    }
}
