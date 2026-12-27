package dev.visudo.client.army;

import dev.visudo.army.OrderKind;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;

/** The orders of fighting units (and the walking orders of workers): move, attack, guard, follow, patrol. */
final class Pilot {
    static final double ARRIVE = 2.0;

    private Pilot() {
    }

    static void tick(Unit u, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        switch (u.order) {
            case IDLE -> idle(u, m, lv, now);
            case MOVE -> move(u, m, lv, now);
            case ATTACK_MOVE -> attackMove(u, m, lv, now);
            case ATTACK -> attack(u, m, lv, now);
            case GUARD -> guard(u, m, lv, now);
            case FOLLOW -> follow(u, m, lv, owner, now);
            case PATROL -> patrol(u, m, lv, now);
            case FISH -> Skills.fish(u, m, lv, now);
            case SPEEDRUN -> Runner.tick(u, m, lv, now);
            case SCOUT -> Surveyor.tick(u, m, lv, now);
            case GEAR -> Skills.gear(u, m, lv, now);
            case SPAR -> Skills.spar(u, m, owner);
            case FARM -> Farmer.tick(u, m, lv, now);
            case PROTECT -> Guardian.protect(u, m, lv, owner, now);
            default -> {
                // MINE and BUILD are the worker's
            }
        }
    }

    // ---- shared helpers ----

    static boolean arrived(Bot m, double x, double y, double z, double tol) {
        return Math.hypot(m.getX() - x, m.getZ() - z) <= tol && Math.abs(m.getY() - y) <= 3.5;
    }

    static double surfaceY(ServerLevel lv, double x, double z, double hint) {
        BlockPos p = new BlockPos(Mth.floor(x), 0, Mth.floor(z));
        if (!lv.hasChunkAt(p)) return hint;
        return lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ());
    }

    /** Asks for a path now and then. Far targets are reached in hops of 40 blocks (a path search has a limited range). */
    static void navTo(Unit u, Bot m, ServerLevel lv, double x, double y, double z, long now) {
        Nav nav = m.getNavigation();
        if (now - u.lastNav < 5) return;
        if (!nav.isDone() && now - u.lastNav < 20) return;
        if (!Nav.reserve(lv)) return; // too many path searches this tick: try again next tick
        u.lastNav = now;
        double dx = x - m.getX(), dz = z - m.getZ();
        double d = Math.hypot(dx, dz);
        if (d > 40) {
            double k = 40 / d;
            x = m.getX() + dx * k;
            z = m.getZ() + dz * k;
            y = surfaceY(lv, x, z, m.getY());
        }
        nav.moveTo(x, y, z, 1.2);
    }

    /** Counts times the unit made no progress; after three it gives up (and its job fails so another unit can try). */
    private static boolean gaveUp(Unit u, Bot m, long now) {
        if (!u.stuck.check(now, m.getX(), m.getZ())) return false;
        u.stuckEvents++;
        u.lastNav = -100;
        if (u.stuckEvents < 3) return false;
        ArmyHub.jobFailed(u, "yo'l topilmadi", false);
        u.idleHere();
        u.label = "Yo'l topilmadi";
        return true;
    }

    private static void finishLeg(Unit u, long now) {
        if (u.jobId != 0) ArmyHub.jobDone(u, "");
        u.idleHere();
    }

    private static LivingEntity engagedEntity(Unit u, Bot m, ServerLevel lv, double maxDist) {
        if (u.engaged == null) return null;
        Entity e = lv.getEntity(u.engaged);
        if (e instanceof LivingEntity le && le.isAlive() && le.distanceToSqr(m) <= maxDist * maxDist) return le;
        u.engaged = null;
        m.setTarget(null);
        if (e instanceof LivingEntity le && le.isAlive()) u.noEngageUntil = ArmyHub.now() + 100;
        return null;
    }

    private static void engage(Unit u, Bot m, LivingEntity e) {
        u.engaged = e.getUUID();
        m.setTarget(e);
        u.stuck.reset();
    }

    /** Looks for something to fight every few ticks; also fights back against whatever just hurt the unit. */
    private static LivingEntity scan(Unit u, Bot m, ServerLevel lv, double cx, double cy, double cz, double r, long now) {
        if (!u.role.fights() || now < u.noEngageUntil || now - u.lastScan < 8) return null;
        u.lastScan = now;
        LivingEntity hb = m.getLastHurtByMob();
        if (hb != null && hb.isAlive() && !(hb instanceof Player) && !Units.isArmy(hb) && m.tickCount - m.getLastHurtByMobTimestamp() < 100) return hb;
        return Units.nearestEnemy(lv, u, m, cx, cy, cz, r);
    }

    private static void keepTarget(Bot m, LivingEntity e) {
        if (m.getTarget() != e) m.setTarget(e);
    }

    private static void goHome(Unit u, Bot m, ServerLevel lv, long now, double tol) {
        if (!u.hasHome) return;
        if (arrived(m, u.homeX, u.homeY, u.homeZ, tol)) {
            if (!m.getNavigation().isDone()) m.getNavigation().stop();
            return;
        }
        navTo(u, m, lv, u.homeX, u.homeY, u.homeZ, now);
    }

    // ---- orders ----

    private static void idle(Unit u, Bot m, ServerLevel lv, long now) {
        if (!u.hasHome) {
            u.homeX = m.getX();
            u.homeY = m.getY();
            u.homeZ = m.getZ();
            u.hasHome = true;
        }
        if (u.role.fights()) {
            double aggro = u.role.aggro;
            LivingEntity e = engagedEntity(u, m, lv, aggro * 2.5);
            if (e == null) {
                e = scan(u, m, lv, m.getX(), m.getY(), m.getZ(), aggro, now);
                if (e != null) engage(u, m, e);
            }
            if (e != null) {
                if (Math.hypot(m.getX() - u.homeX, m.getZ() - u.homeZ) > aggro * 2.0) {
                    u.engaged = null;
                    m.setTarget(null);
                    u.noEngageUntil = now + 100;
                } else {
                    keepTarget(m, e);
                    u.label = "Jang qilmoqda";
                    return;
                }
            }
        }
        goHome(u, m, lv, now, 3.0);
        u.label = OrderKind.IDLE.title;
    }

    private static void move(Unit u, Bot m, ServerLevel lv, long now) {
        u.label = OrderKind.MOVE.title;
        if (arrived(m, u.tx, u.ty, u.tz, ARRIVE)) {
            Wings.fold(m);
            finishLeg(u, now);
            return;
        }
        if (Wings.tick(m, lv, u.tx, u.ty, u.tz, Math.hypot(m.getX() - u.tx, m.getZ() - u.tz) > Wings.FAR, true)) {
            u.label = "Uchmoqda";
            u.stuck.reset();
            return;
        }
        navTo(u, m, lv, u.tx, u.ty, u.tz, now);
        gaveUp(u, m, now);
    }

    private static void attackMove(Unit u, Bot m, ServerLevel lv, long now) {
        LivingEntity e = engagedEntity(u, m, lv, u.role.aggro * 2.5);
        if (e == null) {
            e = scan(u, m, lv, m.getX(), m.getY(), m.getZ(), u.role.aggro, now);
            if (e != null) engage(u, m, e);
        }
        if (e != null) {
            keepTarget(m, e);
            u.label = "Jang qilmoqda";
            return;
        }
        u.label = OrderKind.ATTACK_MOVE.title;
        if (arrived(m, u.tx, u.ty, u.tz, ARRIVE)) {
            finishLeg(u, now);
            return;
        }
        navTo(u, m, lv, u.tx, u.ty, u.tz, now);
        gaveUp(u, m, now);
    }

    private static void attack(Unit u, Bot m, ServerLevel lv, long now) {
        UUID id = u.attackTarget;
        Entity t = id == null ? null : lv.getEntity(id);
        if (!(t instanceof LivingEntity le) || !le.isAlive()) {
            u.idleHere();
            return;
        }
        u.engaged = id;
        keepTarget(m, le);
        u.label = OrderKind.ATTACK.title;
        if (le.distanceToSqr(m) > 20 * 20) navTo(u, m, lv, le.getX(), le.getY(), le.getZ(), now);
    }

    private static void guard(Unit u, Bot m, ServerLevel lv, long now) {
        u.homeX = u.tx;
        u.homeY = u.ty;
        u.homeZ = u.tz;
        u.hasHome = true;
        LivingEntity e = engagedEntity(u, m, lv, u.radius * 2.0 + 8);
        if (e != null && Math.hypot(e.getX() - u.tx, e.getZ() - u.tz) > u.radius * 1.6) {
            u.engaged = null;
            m.setTarget(null);
            u.noEngageUntil = now + 60;
            e = null;
        }
        if (e == null) {
            e = scan(u, m, lv, u.tx, u.ty, u.tz, u.radius, now);
            if (e != null) engage(u, m, e);
        }
        if (e != null) {
            keepTarget(m, e);
            u.label = "Jang qilmoqda";
        } else if (arrived(m, u.tx, u.ty, u.tz, 2.5)) {
            if (!m.getNavigation().isDone()) m.getNavigation().stop();
            u.label = OrderKind.GUARD.title;
        } else {
            navTo(u, m, lv, u.tx, u.ty, u.tz, now);
            u.label = "Postga bormoqda";
        }
        if (u.jobId != 0 && u.jobUntil > 0 && now >= u.jobUntil) {
            ArmyHub.jobDone(u, "");
            u.idleHere();
        }
    }

    private static void follow(Unit u, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        if (owner == null) return;
        if (u.role.fights()) {
            LivingEntity e = engagedEntity(u, m, lv, 30);
            if (e != null && e.distanceToSqr(owner) > 24 * 24) {
                u.engaged = null;
                m.setTarget(null);
                e = null;
            }
            if (e == null) {
                e = scan(u, m, lv, owner.getX(), owner.getY(), owner.getZ(), 10, now);
                if (e != null) engage(u, m, e);
            }
            if (e != null) {
                keepTarget(m, e);
                u.label = "Jang qilmoqda";
                return;
            }
        }
        u.label = OrderKind.FOLLOW.title;
        double d = Math.hypot(m.getX() - owner.getX(), m.getZ() - owner.getZ());
        if (d < 200 && Wings.tick(m, lv, owner.getX(), owner.getY(), owner.getZ(), d > 30 || owner.isFallFlying(), !owner.isFallFlying())) {
            u.label = "Uchmoqda";
            return;
        }
        if (d > 64) {
            m.getNavigation().stop();
            m.warp(lv, owner.getX(), owner.getY(), owner.getZ());
            return;
        }
        double a = u.number() * 2.399963;
        double fx = owner.getX() + Math.cos(a) * 3.5, fz = owner.getZ() + Math.sin(a) * 3.5;
        if (d > 6) navTo(u, m, lv, fx, owner.getY(), fz, now);
        else if (d < 3.5 && !m.getNavigation().isDone()) m.getNavigation().stop();
    }

    private static void patrol(Unit u, Bot m, ServerLevel lv, long now) {
        if (u.patrol.size() < 2) {
            u.idleHere();
            return;
        }
        double[] p = u.patrol.get(u.patrolIdx % u.patrol.size());
        u.tx = p[0];
        u.ty = p[1];
        u.tz = p[2];
        LivingEntity e = engagedEntity(u, m, lv, u.role.aggro * 2.5);
        if (e == null) {
            e = scan(u, m, lv, m.getX(), m.getY(), m.getZ(), u.role.aggro, now);
            if (e != null) engage(u, m, e);
        }
        if (e != null) {
            keepTarget(m, e);
            u.label = "Jang qilmoqda";
            return;
        }
        u.label = OrderKind.PATROL.title;
        if (arrived(m, u.tx, u.ty, u.tz, ARRIVE)) {
            u.patrolIdx = (u.patrolIdx + 1) % u.patrol.size();
            u.stuckEvents = 0;
            return;
        }
        navTo(u, m, lv, u.tx, u.ty, u.tz, now);
        if (u.stuck.check(now, m.getX(), m.getZ())) {
            u.patrolIdx = (u.patrolIdx + 1) % u.patrol.size();
            u.lastNav = -100;
        }
    }
}
