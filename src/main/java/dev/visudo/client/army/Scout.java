package dev.visudo.client.army;

import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

/**
 * Izlovchi: ko'rinmayotgan narsani o'yinchidek qidiradi. G'or va yo'laklarning hali ko'rilmagan tomoniga yuradi, ochiq joy
 * qolmasa, ruda ko'p uchraydigan balandlikka zinapoya kovlab tushib, shaxta yo'lagi ochadi.
 */
final class Scout {
    private static final int LEG = 24;

    private BlockPos goal;
    private long since, pickAt;
    private BlockPos leg;
    private int turns, gasps, floods;
    private long awayUntil;
    private double heading = Double.NaN;

    void reset() {
        goal = leg = null;
    }

    BlockPos goal() {
        return goal != null ? goal : leg;
    }

    /** Ko'rilgan joyning eng qulay chekkasiga boradi. False - bunday joy yo'q. */
    boolean wander(Unit u, Bot m, ServerLevel lv, int radius, ToDoubleFunction<BlockPos> score, long now) {
        if (goal != null) {
            int r = u.delver.go(u, m, lv, goal, 2, now);
            if (r == Delver.WORKING && now - since < 700) return true;
            if (r == Delver.DONE) u.sight.survey(lv, m, now);
            u.sight.visited(lv, goal, r == Delver.DONE ? 0 : 4);
            goal = null;
            pickAt = now + (r == Delver.DONE ? 6 : 0); // yetib kelgach, bir oz atrofga qaraydi
        }
        if (now < pickAt) return true;
        goal = u.sight.edge(lv, m, radius, score);
        since = now;
        pickAt = now + 20;
        return goal != null;
    }

    /** Ruda izlaydi: {@code common} - o'sha ruda eng ko'p uchraydigan balandlik. */
    void prospect(Unit u, Bot m, ServerLevel lv, int common, long now) {
        if (Double.isNaN(heading)) heading = m.getId() * 2.4;
        double surface = Pilot.surfaceY(lv, m.getX(), m.getZ(), m.getY());
        boolean under = m.getY() < surface - 4;
        // yer yuzasi past joy: ruda balandligi osmonda qoladi, unga zina qurilmaydi - yuza ostidagi toshdan izlanadi
        int level = (int) Math.min(common, surface - 7);
        if (level < lv.getMinY() + 5) { // ostida kovlaydigan tosh ham yo'q: boshqa joyga
            Survivor.explore(u, u.wander, m, lv, now);
            return;
        }
        if (now < awayUntil && Math.hypot(m.getX() - u.wander.ex, m.getZ() - u.wander.ez) > 8) { // bu yer sernam: quruqroq joyga ko'chmoqda
            u.wander.exploreSince = now;
            Survivor.explore(u, u.wander, m, lv, now);
            return;
        }
        if (!under && leg == null && level < surface - 6 && wet(m, lv)) { // suv ostiga kovlansa, suv bosadi: quruqroq joyga o'tadi
            Survivor.explore(u, u.wander, m, lv, now);
            return;
        }
        boolean fit = m.getHealth() > 12 && (!m.survival || m.getOffhandItem().is(net.minecraft.world.item.Items.SHIELD)); // qalqonsiz yoki yarador holda g'orga kirmaydi
        if (!fit) goal = null;
        if (fit && (leg == null || goal != null)) { // avval g'orlar: u yerda bir qarashda yuzlab blok ko'rinadi
            boolean cave = wander(u, m, lv, 40, p -> {
                if (p.getY() > m.getY() + 14 || p.getY() > surface - 5) return Double.POSITIVE_INFINITY;
                double off = Math.abs(p.getY() - level), was = Math.abs(m.getY() - level), d = Math.sqrt(p.distSqr(m.blockPosition()));
                if (was > 14 && off > was - 3) return Double.POSITIVE_INFINITY; // hali uzoq: faqat kerakli balandlikka yaqinlashtiradigani
                double s = d + Math.max(0, off - was) * 3 + off * 0.3;
                return s > (under ? 75 : 45) ? Double.POSITIVE_INFINITY : s;
            }, now);
            if (cave) return;
        }
        if (leg == null) {
            double dy = level - m.getY();
            if (Math.abs(dy) > 6) { // zinapoya: har blokka bir qadam
                double run = Math.min(LEG, Math.abs(dy));
                leg = BlockPos.containing(m.getX() + Math.cos(heading) * run, m.getY() + Math.signum(dy) * run, m.getZ() + Math.sin(heading) * run);
            } else {
                leg = BlockPos.containing(m.getX() + Math.cos(heading) * LEG, level, m.getZ() + Math.sin(heading) * LEG);
                if (++turns % 5 == 0) heading += Math.PI / 2; // uzoqqa ketib qolmaydi: katta to'rtburchak bo'ylab
            }
            since = now;
        }
        if (u.care.gasps != gasps) { // suv bosdi: boshqa tomonga
            gasps = u.care.gasps;
            u.delver.reset();
            leg = null;
            heading += 2.4;
            if (++floods >= 2) { // ikkinchi marta: 120 blok nariga
                floods = 0;
                awayUntil = now + 2400;
                u.wander.ex = m.getX() + Math.cos(heading) * 120;
                u.wander.ez = m.getZ() + Math.sin(heading) * 120;
                u.wander.hasExplore = true;
            }
            return;
        }
        int r = u.delver.go(u, m, lv, leg, 2, now);
        if (r == Delver.WORKING && now - since < 1600) return;
        if (r != Delver.DONE) heading += 1.9;
        leg = null;
    }

    /**
     * Zinapoyaning boshi suv ostidan o'tadimi: shunda shaxtani suv bosadi. Avval boshqa tomonlarga ham qaraydi va quruq tomonga
     * buriladi; hamma tomon suv bo'lsa, true.
     */
    private boolean wet(Bot m, ServerLevel lv) {
        for (int k = 0; k < 8; k++) {
            double h = heading + k * Math.PI / 4;
            boolean dry = true;
            for (int f = 0; f <= 16 && dry; f += 2) {
                for (int side = -3; side <= 3 && dry; side += 3) {
                    int x = Mth.floor(m.getX() + Math.cos(h) * f - Math.sin(h) * side), z = Mth.floor(m.getZ() + Math.sin(h) * f + Math.cos(h) * side);
                    BlockPos p = new BlockPos(x, 0, z);
                    dry = !lv.hasChunkAt(p) || lv.getFluidState(p.atY(lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z) - 1)).isEmpty();
                }
            }
            if (!dry) continue;
            heading = h;
            return false;
        }
        return true;
    }
}
