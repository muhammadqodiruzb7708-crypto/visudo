package dev.visudo.client.army;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

/**
 * Razvedka: botlar belgilangan hududga yoyilib, uni kezib chiqadi. Kema, piramida, portal kabi narsa ko'rinsa, borib atrofini
 * aylanadi va {@link Atlas} ga yozadi. Sid topilgach qaytadi.
 */
final class Surveyor {
    /** Bitta birlikning holati. */
    static final class State {
        int gx, gz;
        boolean going;
        long since, viewSince, started;
        Atlas.Suspect suspect;
        int view;
        double lastFar;
    }

    private static final int STEP = 96, VIEWS = 14;

    /** Tajribada: sid topilsa ham davom etadi. */
    static boolean forever;

    private Surveyor() {
    }

    static void tick(Unit u, Bot m, ServerLevel lv, long now) {
        if (m.survival && Care.tick(u, m, lv, now)) return;
        if (!m.survival) u.sight.look(lv, m, 30, 110, now);
        Atlas a = Atlas.get();
        State s = u.survey;
        if (a == null) return;
        if (s.started == 0) s.started = now;
        if (a.full != null && !forever) {
            u.label = "Sid topildi";
            u.idleHere();
            return;
        }
        if (s.suspect != null && s.suspect.closed) s.suspect = null;
        if (s.suspect == null && now % 10 == 0) {
            s.suspect = a.open(u.id, lv.dimension(), m.getX(), m.getZ(), 120, now);
            s.view = 0;
            s.viewSince = now;
        }
        if (s.suspect != null) study(u, m, lv, a, s, now);
        else roam(u, m, lv, a, s, now);
    }

    /** Shubhali joyni har tomondan ko'radi: avval ustidan, keyin yaqinroqdan aylanib. */
    private static void study(Unit u, Bot m, ServerLevel lv, Atlas a, State s, long now) {
        Atlas.Suspect q = s.suspect;
        q.claimed = u.id;
        q.claimedAt = now;
        u.label = "Inshootni ko'zdan kechirmoqda (" + q.seen.size() + " blok)";
        if (s.view >= VIEWS) {
            a.dismiss(q);
            s.suspect = null;
            return;
        }
        double r = s.view < 7 ? 13 : 7, ang = s.view * Math.PI * 2 / 7 + (s.view >= 7 ? 0.45 : 0);
        double x = q.at.getX() + Math.cos(ang) * r, z = q.at.getZ() + Math.sin(ang) * r, d = Math.hypot(x - m.getX(), z - m.getZ());
        if (d > 60) s.viewSince = Math.max(s.viewSince, now - 200);
        if (d < 3 || now - s.viewSince > (d > 40 ? 600 : 160)) {
            if (now - s.viewSince > 25 || d >= 3) {
                s.view++;
                s.viewSince = now;
            }
            return;
        }
        double y = Pilot.surfaceY(lv, x, z, m.getY());
        if (y - q.at.getY() > 14 && lv.dimension() == net.minecraft.world.level.Level.OVERWORLD && lv.getFluidState(BlockPos.containing(x, y - 1, z)).is(FluidTags.WATER)) y = q.at.getY() + 8;
        go(u, m, lv, x, y, z, now);
        if (m.isInWater()) dive(m, q.at.getY() + 5, d);
    }

    /** Chuqurdagi kemani ko'rish uchun sho'ng'iydi, nafasi kamayganda ko'tariladi. */
    private static void dive(Bot m, double y, double d) {
        if (m.getAirSupply() < 120 || m.getY() < y) m.setJumping(true);
        else if (m.getY() > y + 3 && m.getAirSupply() > 200 && d < 30) {
            m.setJumping(false);
            m.setDeltaMovement(m.getDeltaMovement().add(0, -0.04, 0)); // o'yinchi Shift bosib cho'kkandek
        }
    }

    private static void go(Unit u, Bot m, ServerLevel lv, double x, double y, double z, long now) {
        Pilot.navTo(u, m, lv, x, y, z, now);
        if (u.stuck.check(now, m.getX(), m.getZ())) u.lastNav = -100;
    }

    /** Hali hech kim bormagan eng yaqin katakka yuradi; boshqa razvedkachilardan uzoqroqni afzal ko'radi. */
    private static void roam(Unit u, Bot m, ServerLevel lv, Atlas a, State s, long now) {
        double left = Math.hypot(s.gx - m.getX(), s.gz - m.getZ());
        if (s.going && (left < 24 || a.walked(lv.dimension(), s.gx, s.gz) || now - s.since > 900 && left > s.lastFar - 20)) {
            a.walk(lv.dimension(), s.gx, s.gz); // yetdi yoki yetib bo'lmadi: qayta tanlanmaydi
            s.going = false;
        }
        if (s.going && now - s.since > 900) {
            s.since = now;
            s.lastFar = left;
        }
        if (!s.going) {
            double low = Double.MAX_VALUE;
            int n = (int) (u.radius / STEP);
            for (int i = -n; i <= n; i++) {
                for (int k = -n; k <= n; k++) {
                    int x = (int) u.tx + i * STEP, z = (int) u.tz + k * STEP;
                    if (i * i + k * k > n * n || a.walked(lv.dimension(), x, z)) continue;
                    double cost = Math.hypot(x - m.getX(), z - m.getZ()) + 0.15 * Math.hypot(x - u.tx, z - u.tz);
                    if (cost >= low) continue;
                    for (Unit o : ArmyHub.unitsForTest()) {
                        if (o == u || o.order != u.order || o.bot == null) continue;
                        double d = Math.min(o.survey.going ? Math.hypot(o.survey.gx - x, o.survey.gz - z) : 1e9, Math.hypot(o.bot.getX() - x, o.bot.getZ() - z));
                        cost += Math.max(0, 420 - d) * 0.8;
                    }
                    if (cost >= low) continue;
                    low = cost;
                    s.gx = x;
                    s.gz = z;
                    s.going = true;
                }
            }
            s.since = now;
            s.lastFar = Math.hypot(s.gx - m.getX(), s.gz - m.getZ());
            if (!s.going) {
                u.label = "Hudud ko'rib chiqildi";
                u.idleHere();
                return;
            }
        }
        u.label = "Hududni kezmoqda, " + a.status;
        go(u, m, lv, s.gx, Pilot.surfaceY(lv, s.gx, s.gz, m.getY()), s.gz, now);
    }
}
