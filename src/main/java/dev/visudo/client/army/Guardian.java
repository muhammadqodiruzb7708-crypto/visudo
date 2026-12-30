package dev.visudo.client.army;

import dev.visudo.army.OrderKind;
import dev.visudo.army.Role;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.AABB;

/**
 * Tansoqchilar: egasining atrofida halqa bo'lib yuradi va unga xavf solgan mobni birinchi navbatda uradi. Nishonlar
 * bo'linadi, hamma bitta zombiga yopishib qolmaydi. O'yinchilarga hech qachon hujum qilinmaydi.
 */
final class Guardian {
    /** Egasi himoyada ekan, shuncha askar va o'qchi doim bo'lishi kerak; halok bo'lgani o'rniga yangisi keladi. */
    record Squad(int soldiers, int archers, int radius) {
    }

    private record Threat(LivingEntity mob, double score) {
    }

    private static final int RESPAWN_TICKS = 200, FAR = 48;
    private static Squad squad;
    private static long nextSpawn, scannedAt = -100;
    private static List<Threat> threats = List.of();
    private static final Map<UUID, Integer> taken = new HashMap<>();

    private Guardian() {
    }

    static void set(Squad s) {
        squad = s;
        nextSpawn = 0;
    }

    static Squad squad() {
        return squad;
    }

    /** Har tickda bir marta: xavflarni sanaydi, tarkibni to'ldiradi. Yangi askar kerak bo'lsa rolini qaytaradi. */
    static Role tick(Collection<Unit> units, ServerPlayer owner, ServerLevel lv, long now) {
        if (squad == null) return null;
        if (now - scannedAt >= 5) {
            scannedAt = now;
            threats = scan(owner, lv, squad.radius);
        }
        taken.clear();
        for (Unit u : units) if (u.order == OrderKind.PROTECT && u.engaged != null) taken.merge(u.engaged, 1, Integer::sum);
        int soldiers = 0, archers = 0;
        for (Unit u : units) {
            if (u.order == OrderKind.IDLE && u.role.fights() && u.jobId == 0) u.setOrder(OrderKind.PROTECT); // bo'sh turgan jangchi ham qo'shiladi
            if (u.order != OrderKind.PROTECT) continue;
            if (u.role == Role.SOLDIER) soldiers++;
            else if (u.role == Role.ARCHER) archers++;
        }
        if (now < nextSpawn || (soldiers >= squad.soldiers && archers >= squad.archers)) return null;
        nextSpawn = now + (threats.isEmpty() ? 20 : RESPAWN_TICKS);
        return soldiers < squad.soldiers ? Role.SOLDIER : Role.ARCHER;
    }

    /** Egasini nishonga olgan mob masofadan qat'i nazar birinchi; qolgan yovuz moblar egasiga yaqinligi bo'yicha. */
    private static List<Threat> scan(ServerPlayer owner, ServerLevel lv, double r) {
        List<Threat> out = new ArrayList<>();
        AABB box = owner.getBoundingBox().inflate(r, Math.min(r, 12), r);
        LivingEntity hurt = owner.getLastHurtByMob();
        for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
            if (!(e instanceof Mob m)) continue;
            boolean angry = m.getTarget() == owner || e == hurt;
            if (!angry && !Units.isEnemy(e, Role.ARCHER)) continue;
            double d = Math.sqrt(e.distanceToSqr(owner));
            out.add(new Threat(e, d - (angry ? 100 : 0) - (e instanceof Creeper ? 6 : 0)));
        }
        out.sort(Comparator.comparingDouble(Threat::score));
        return out;
    }

    static void protect(Unit u, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        if (owner == null) return;
        u.label = OrderKind.PROTECT.title;
        double d = Math.sqrt(m.distanceToSqr(owner));
        if (m.level() == owner.level() && d < 200 && Wings.tick(m, lv, owner.getX(), owner.getY(), owner.getZ(), d > 30 || owner.isFallFlying(), !owner.isFallFlying())) {
            u.engaged = null;
            u.label = "Uchmoqda";
            return;
        }
        if (m.level() != owner.level() || d > FAR) { // ortda qolib ketsa yoki egasi boshqa olamga o'tsa, yoniga keladi
            u.engaged = null;
            m.setTarget(null);
            m.getNavigation().stop();
            if (owner.onGround() && owner.level() instanceof ServerLevel to) m.warp(to, owner.getX(), owner.getY(), owner.getZ());
            return;
        }
        LivingEntity e = pick(u, m);
        if (e != null) {
            u.engaged = e.getUUID();
            if (e instanceof Creeper c && c.getSwellDir() > 0 && m.distanceToSqr(c) < 25) { // portlashga tayyor: orqaga
                m.setTarget(null);
                m.getMoveControl().setWantedPosition(m.getX() * 2 - c.getX(), m.getY(), m.getZ() * 2 - c.getZ(), 1.0);
                u.label = "Portlashdan qochmoqda";
                return;
            }
            if (m.getTarget() != e) m.setTarget(e);
            u.label = "Sizni himoya qilmoqda";
            return;
        }
        u.engaged = null;
        m.setTarget(null);
        double a = u.number() * 2.399963, ring = u.role == Role.ARCHER ? 2.5 : 4;
        double x = owner.getX() + Math.cos(a) * ring, z = owner.getZ() + Math.sin(a) * ring;
        if (Math.hypot(m.getX() - x, m.getZ() - z) > 3 || Math.abs(m.getY() - owner.getY()) > 3) Pilot.navTo(u, m, lv, x, owner.getY(), z, now);
        else if (!m.getNavigation().isDone()) m.getNavigation().stop();
    }

    /** Eng xavflisi, lekin unga allaqachon ikki kishi ketgan bo'lsa keyingisi. */
    private static LivingEntity pick(Unit u, Bot m) {
        LivingEntity spare = null;
        for (Threat t : threats) {
            if (!t.mob.isAlive() || t.mob.level() != m.level() || t.score > -50 && !Sight.notices(m, t.mob, 64)) continue;
            boolean mine = t.mob.getUUID().equals(u.engaged);
            if (mine || taken.getOrDefault(t.mob.getUUID(), 0) < 2) {
                if (!mine) taken.merge(t.mob.getUUID(), 1, Integer::sum);
                return t.mob;
            }
            if (spare == null) spare = t.mob;
        }
        return spare;
    }

    static void clear() {
        squad = null;
        threats = List.of();
        scannedAt = -100;
    }
}
