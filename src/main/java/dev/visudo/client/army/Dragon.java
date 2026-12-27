package dev.visudo.client.army;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * End: avval minoralardagi kristallar, keyin ajdaho. Kristall portlashi yaqindan o'ldiradi, shuning uchun bot minora chetiga
 * bo'yi bilan yashirinadigan chuqurcha qiladi: ko'zi kristallning tepasini ko'radi, tanasi esa blok ortida qoladi.
 * Ajdaho faqat markaziy ustunga qo'nganda (yoki yonidan uchib o'tganda) qilich bilan uriladi; nafas bulutidan chetga chiqiladi.
 */
final class Dragon {
    /** Kristall markazidan shuncha blok narida yashirinadi: qo'l yetadi, portlash esa blokka uriladi. */
    private static final int AWAY = 3;

    private Dragon() {
    }

    static void tick(Unit u, Bot m, ServerLevel lv, Runner.State s, long now) {
        u.delver.wild = true;
        EnderDragon d = lv.getDragons().stream().findFirst().orElse(null);
        var fight = lv.getDragonFight();
        if (fight != null && fight.hasPreviouslyKilledDragon() && (d == null || d.isDeadOrDying())) {
            won(u, m, lv, s, now);
            return;
        }
        Vec3 fog = clouds(m, lv);
        if (fog == null && m.getHealth() <= 9 && m.onGround() && Delver.blocks(m) >= 9 && (d == null || !sitting(d) || Math.hypot(m.getX() - d.getX(), m.getZ() - d.getZ()) > 13)) {
            u.care.shelterSince = now;
            return;
        }
        double out = Math.hypot(m.getX(), m.getZ());
        if (d == null || !sitting(d)) {
            if (fog != null && Care.unbox(u, m, lv, fog.x, fog.z, now)) return;
            if (fog != null && grounded(m, lv)) { // ajdaho otgan bulutdan chiqadi
                u.label = "Ajdaho bulutidan qochmoqda";
                u.care.fastUntil = now + 10;
                if (s.refuge == null || now - s.refugeAt > 60 || clouded(lv, Vec3.atBottomCenterOf(s.refuge))) {
                    s.refuge = refuge(m, lv, fog);
                    s.refugeAt = now;
                    u.delver.reset();
                }
                double gx = s.refuge.getX() + 0.5, gz = s.refuge.getZ() + 0.5;
                BlockPos ahead = Delver.feet(m).relative(Direction.getApproximateNearest(gx - m.getX(), 0, gz - m.getZ()));
                boolean step = !Delver.open(lv, ahead) && Delver.open(lv, ahead.above()) && Delver.open(lv, ahead.above(2));
                if (step || Delver.open(lv, ahead) && Delver.open(lv, ahead.above())) {
                    u.delver.pause();
                    m.dash = true;
                    m.sure = out < 40;
                    if (step && m.onGround()) { // bir blokli pog'ona: sakrab chiqadi
                        m.setJumping(true);
                        m.hop = true;
                    }
                    m.getMoveControl().setWantedPosition(gx, m.getY(), gz, 1.0);
                } else { // baland devor: kovlab chiqadi
                    u.delver.go(u, m, lv, s.refuge, 1, now);
                }
                return;
            }
            if (grounded(m, lv)) s.falling = false;
            // minora ustida bulutdan ham, zarbadan ham qochib bo'lmaydi: pastga sakraydi
            if (out < 75 && !grounded(m, lv) && (s.falling || fog != null || m.getHealth() <= 9)) {
                s.falling = true;
                if (!m.onGround() || descend(u, m, lv, s, now)) return;
            }
        }
        List<EndCrystal> all = lv.getEntitiesOfClass(EndCrystal.class, new AABB(-60, 0, -60, 60, 140, 60), EndCrystal::isAlive);
        if (!all.isEmpty() && (Runner.mend(u, m, lv, now) || stock(u, m, lv, s, out, now))) return; // kristallar tugagach blok kerak emas
        if (!all.isEmpty()) {
            crystals(u, m, lv, s, all, now);
            return;
        }
        if (out > 40) {
            Runner.stage(u, s, "End oroliga bormoqda", now);
            u.delver.go(u, m, lv, new BlockPos(0, 64, 0), 24, now);
            return;
        }
        if (d != null) duel(u, m, lv, s, d, now);
    }

    static boolean sitting(EnderDragon d) {
        return d.getPhaseManager().getCurrentPhase().isSitting();
    }

    private static boolean grounded(Bot m, ServerLevel lv) {
        return m.getY() < 72 && column(lv, BlockPos.containing(m.getX(), m.getY() - 0.5, m.getZ()), 3);
    }

    /** Shu katakdan pastga {@code deep} blok ichida orol yuzasi bormi. */
    private static boolean column(ServerLevel lv, BlockPos p, int deep) {
        for (int i = 0; i <= deep; i++) {
            BlockPos q = p.below(i);
            if (lv.getBlockState(q).is(Blocks.END_STONE)) return true;
            if (!Delver.open(lv, q)) return false;
        }
        return false;
    }

    /** Minoralarga chiqish uchun blok yetarli bo'lsin. Balandda bo'lsa, avval orolga tushadi. */
    private static boolean stock(Unit u, Bot m, ServerLevel lv, Runner.State s, double out, long now) {
        int have = Delver.blocks(m);
        if (out > 75 || (!s.quarry && have >= (s.crystal == null ? 45 : 12))) return false;
        if (!m.onGround()) return true;
        if (grounded(m, lv)) return Runner.quarry(u, m, lv, s, now, 45, 170, "End: blok yig'moqda");
        s.quarry = true;
        if (!descend(u, m, lv, s, now)) s.quarry = false;
        return true;
    }

    /**
     * Balanddan orol yuzasiga tushadi: chelakda suvi bo'lsa sakraydi (qo'nishda ostiga quyadi, qarang: Bot.clutch), bo'lmasa o'z
     * zinapoyasidan. False - tushadigan joy topilmadi.
     */
    private static boolean descend(Unit u, Bot m, ServerLevel lv, Runner.State s, long now) {
        s.crystal = null;
        s.post = null;
        u.label = "Pastga tushmoqda";
        BlockPos f = Delver.feet(m), best = null;
        if (m.getInventory().countItem(net.minecraft.world.item.Items.WATER_BUCKET) == 0 && !column(lv, f.below(), 5)) {
            BlockPos floor = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(f.getX() * 3 / 5, 0, f.getZ() * 3 / 5));
            return u.delver.go(u, m, lv, floor, 3, now) != Delver.FAIL;
        }
        for (BlockPos p : BlockPos.betweenClosed(f.offset(-6, 0, -6), f.offset(6, 0, 6))) {
            if (!Delver.open(lv, p) || !column(lv, p, 80) || best != null && p.distSqr(f) >= best.distSqr(f)) continue;
            boolean clear = true; // o'sha katakkacha to'g'ri yo'l ochiq
            for (double k = 0; k <= 1 && clear; k += 0.1) {
                BlockPos w = BlockPos.containing(m.getX() + (p.getX() + 0.5 - m.getX()) * k, f.getY(), m.getZ() + (p.getZ() + 0.5 - m.getZ()) * k);
                clear = Delver.open(lv, w) && Delver.open(lv, w.above());
            }
            if (clear) best = p.immutable();
        }
        if (best != null) {
            u.delver.pause();
            m.sure = true;
            m.dash = true;
            m.getMoveControl().setWantedPosition(best.getX() + 0.5, m.getY(), best.getZ() + 0.5, 1.0);
            return true;
        }
        // chuqurchada: tepaga chiqib, chetga boradi
        if (s.goal == null || s.goal.distManhattan(f) > 16) {
            Direction d = s.side != null ? s.side : Direction.from2DDataValue(s.tries++ % 4);
            s.goal = f.above(2).relative(d, 5);
        }
        int r = u.delver.go(u, m, lv, s.goal, 1, now);
        if (r != Delver.WORKING) {
            s.goal = null;
            s.side = null;
        }
        return r != Delver.FAIL;
    }

    // ---- kristallar ----

    private static void crystals(Unit u, Bot m, ServerLevel lv, Runner.State s, List<EndCrystal> all, long now) {
        Runner.stage(u, s, "Kristallarni portlatmoqda", now);
        u.label = "Kristallar: " + all.size() + " ta qoldi";
        if (s.crystal == null || !s.crystal.isAlive()) {
            s.crystal = null;
            s.post = null;
            for (EndCrystal c : all) if (s.crystal == null || cost(m, c) < cost(m, s.crystal)) s.crystal = c;
        }
        EndCrystal c = s.crystal;
        BlockPos top = c.blockPosition().below(); // kristall ostidagi blok
        if (s.post != null && now - s.postSince > 1200) { // bu tomondan bo'lmayapti: boshqa tomondan
            u.wander.bad.add((s.wide ? s.post.below() : s.post.above()).asLong());
            s.post = null;
            u.delver.reset();
        }
        if (s.post == null) {
            Direction side = null;
            double best = Double.MAX_VALUE;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos p = top.relative(dir, AWAY);
                double q = Math.hypot(p.getX() - m.getX(), p.getZ() - m.getZ()) + (u.wander.bad.contains(p.asLong()) ? 1000 : 0);
                if (q < best) {
                    best = q;
                    side = dir;
                }
            }
            // ingichka minora: yonida, ustidan bir pog'ona pastda turadi - portlashni minoraning o'zi to'sadi. Keng minorada obsidianni
            // kovlash uzoq: ustida, ikki blok devor ortida, devordan bosh barobar yuqorida turadi
            s.wide = lv.getBlockState(top.relative(side, AWAY).below()).is(Blocks.OBSIDIAN);
            s.post = s.wide ? top.relative(side, AWAY).above() : top.relative(side, AWAY).below();
            s.postSince = now;
        }
        BlockPos f = Delver.feet(m);
        if (!f.equals(s.post)) {
            if (f.distManhattan(s.post) > 5 && !m.onGround()) return; // yiqilyapti
            if (u.delver.go(u, m, lv, s.post, 0, now) == Delver.FAIL) {
                if (Delver.blocks(m) < 45) s.quarry = true; // ko'prikka blok yetmayapti: avval pastga tushib yig'adi
                u.wander.bad.add((s.wide ? s.post.below() : s.post.above()).asLong());
                s.post = null;
            }
            return;
        }
        m.getMoveControl().halt();
        Direction in = Direction.getApproximateNearest(top.getX() - f.getX(), 0, top.getZ() - f.getZ());
        s.side = in.getOpposite();
        for (int y = s.wide ? -1 : 0; y <= (s.wide ? 0 : 1); y++) { // kristall tomoni yopiq bo'lsin
            BlockPos wall = f.above(y).relative(in);
            if (Delver.open(lv, wall)) {
                if (now % 4 == 0) Delver.put(m, lv, wall);
                return;
            }
        }
        // devorga taqalib qolsa, tepasidan ko'rinmaydi: katakning tashqi yarmida turadi
        double px = f.getX() + 0.5 - in.getStepX() * 0.15, pz = f.getZ() + 0.5 - in.getStepZ() * 0.15;
        if (Math.hypot(px - m.getX(), pz - m.getZ()) > 0.12) {
            m.sure = true;
            m.getMoveControl().setWantedPosition(px, m.getY(), pz, 0.3);
            if (now - s.phaseAt > 60) s.phaseAt = now; // 1-2 soniya markazlashadi, bo'lmasa shu holicha uradi
            if (now - s.phaseAt < 40) return;
        }
        Vec3 eye = m.getEyePosition(), aim = null;
        BlockHitResult hit = null;
        for (double y = 1.95; y >= 1.0; y -= 0.25) {
            aim = new Vec3(c.getX() - in.getStepX() * 0.95, c.getY() + y, c.getZ() - in.getStepZ() * 0.95);
            hit = lv.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, m));
            if (hit.getType() != HitResult.Type.BLOCK) break;
        }
        if (hit.getType() == HitResult.Type.BLOCK) { // panjara
            Survivor.mine(u, u.wander, m, lv, hit.getBlockPos(), now, true);
            return;
        }
        m.getLookControl().setLookAt(aim.x, aim.y, aim.z);
        if (c.getBoundingBox().distanceToSqr(eye) > 9 || m.getAttackStrengthScale(0.5f) < 1) return;
        m.attack(c);
        m.swing(InteractionHand.MAIN_HAND);
        s.crystal = null;
        s.post = null;
        u.delver.reset();
    }

    private static double cost(Bot m, EndCrystal c) {
        return Math.hypot(c.getX() - m.getX(), c.getZ() - m.getZ()) + Math.max(0, c.getY() - m.getY()) * 1.5;
    }

    // ---- ajdaho ----

    /**
     * Ajdaho markaziy ustunga qo'nganda boshi oldida, tegib ketmaydigan masofada turib uradi. Olov purkasa yoki uchib ketsa,
     * chetga chiqadi: uning boshi va qanotlari tegsa ham, nafas buluti ham zarar beradi.
     */
    private static void duel(Unit u, Bot m, ServerLevel lv, Runner.State s, EnderDragon d, long now) {
        Runner.stage(u, s, "Ajdaho bilan jang", now);
        u.label = "Ajdaho: " + Math.round(d.getHealth()) + " jon";
        BlockPos spire = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.ZERO);
        if (Care.unbox(u, m, lv, m.getX() * 2, m.getZ() * 2, now)) return;
        m.sure = true; // orol o'rtasida tubsiz jar yo'q: egilib sekinlashsa, bulutdan chiqib ulgurmaydi
        Vec3 fog = clouds(m, lv);
        if (fog != null) { // nafas buluti ichida: avval undan chiqadi
            double fx = fog.x - m.getX(), fz = fog.z - m.getZ(), dx = m.getX() - d.getX(), dz = m.getZ() - d.getZ(), n = Math.max(0.1, Math.hypot(dx, dz)), k = Math.max(0.1, Math.hypot(fx, fz));
            u.care.fastUntil = now + 10;
            hit(m, d);
            m.dash = true;
            m.getMoveControl().setWantedPosition(m.getX() + fx / k * 3 + dx / n * 2, m.getY(), m.getZ() + fz / k * 3 + dz / n * 2, 1.0);
            return;
        }
        double cx = 0.5, cz = 0.5, r = Math.hypot(m.getX() - cx, m.getZ() - cz), me = Math.atan2(m.getZ() - cz, m.getX() - cx);
        if (r > 26 || Math.abs(m.getY() - spire.getY()) > 9) {
            u.delver.go(u, m, lv, BlockPos.containing(cx + Math.cos(me) * 14, spire.getY() - 4, cz + Math.sin(me) * 14), 4, now);
            return;
        }
        hit(m, d);
        if (now < s.freeUntil && s.free != null) { // chuqurga tushib qolgan: zinapoya qilib chiqadi
            if (u.delver.go(u, m, lv, s.free, 1, now) == Delver.WORKING) return;
            s.freeUntil = 0;
        }
        boolean sits = sitting(d);
        var phase = d.getPhaseManager().getCurrentPhase().getPhase();
        if (phase != s.phase) {
            s.phase = phase;
            s.phaseAt = now;
        }
        if (sits) u.care.fastUntil = now + 3; // yonida turib ovqatlanmaydi
        double head = Math.atan2(d.head.getZ() - d.getZ(), d.head.getX() - d.getX());
        // bo'kirish 40 tick davom etadi, keyin olov: oxirida qochib ulgurish kerak
        boolean chance = phase == EnderDragonPhase.SITTING_SCANNING || phase == EnderDragonPhase.SITTING_ATTACKING && now - s.phaseAt < 20;
        double ax = cx, az = cz, want = 15;
        if (sits) {
            ax = d.getX();
            az = d.getZ();
            me = Math.atan2(m.getZ() - az, m.getX() - ax);
            double turn = Math.IEEEremainder(head - me, Math.PI * 2);
            want = 12;
            if (m.getHealth() <= 11) { // tiklanib oladi
                want = 17;
                u.care.fastUntil = Math.hypot(m.getX() - ax, m.getZ() - az) > 13 ? 0 : now + 3;
            } else if (chance) {
                want = safe(m, d, head);
                if (clouded(lv, spot(m, ax, az, head, want))) {
                    want = 10.5;
                    me = head - Math.signum(turn == 0 ? 1 : turn) * 0.8;
                } else {
                    me = head;
                }
            } else { // olov bulutining chetida kutadi: u tugashi bilan bosh yonida bo'ladi
                want = 10.5;
                me = head - Math.signum(turn == 0 ? 1 : turn) * 0.8;
            }
        } else if (m.getHealth() <= 12) {
            want = 20;
        }
        Vec3 to = spot(m, ax, az, me, want);
        if (danger(m.getBoundingBox(), d)) to = spot(m, ax, az, Math.atan2(m.getZ() - az, m.getX() - ax), want + 1.5);
        else for (int k = 1; k <= 12 && clouded(lv, to); k++) to = spot(m, ax, az, me + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * 0.45, Math.max(want, 11)); // bulutsiz tomonga
        if (Math.hypot(to.x - m.getX(), to.z - m.getZ()) < 1.5 || s.still == null || s.still.distanceToSqr(m.position()) > 1) {
            s.still = m.position();
            s.stillSince = now;
        } else if (now - s.stillSince > 50) { // yurmoqchi, lekin joyidan jilmayapti
            s.free = lv.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(to));
            s.freeUntil = now + 200;
            s.still = null;
            u.delver.reset();
        }
        if (Math.hypot(to.x - m.getX(), to.z - m.getZ()) > 0.25) {
            // markazdagi ustun va qanotlar orqali emas, aylanib boradi
            double far = Math.hypot(m.getX() - ax, m.getZ() - az), dir = Math.atan2(m.getZ() - az, m.getX() - ax), goal = Math.atan2(to.z - az, to.x - ax);
            double turn = Math.IEEEremainder(goal - dir, Math.PI * 2);
            if (Math.abs(turn) > 0.6) to = spot(m, ax, az, dir + Math.signum(turn) * 0.4, Math.max(want, Math.min(far, 14)));
            m.dash = Math.hypot(to.x - m.getX(), to.z - m.getZ()) > 2;
            m.getMoveControl().setWantedPosition(to.x, m.getY(), to.z, Math.hypot(to.x - m.getX(), to.z - m.getZ()) < 0.8 ? 0.4 : 1.0);
        } else {
            m.getMoveControl().halt();
        }
    }

    /** Ajdahoning boshi va bo'yni atrofidagi bir blok zarar beradi (o'yin qoidasi). */
    private static boolean danger(AABB box, EnderDragon d) {
        box = box.expandTowards(0, 1.3, 0).expandTowards(0, -1, 0); // sakraganda ham tegmasin
        for (EnderDragonPart p : d.getSubEntities()) {
            if ((p == d.head || p.name.equals("neck")) && p.getBoundingBox().inflate(1.1).intersects(box)) return true;
        }
        return false;
    }

    /** Boshi ro'parasida zarar tegmaydigan eng yaqin masofa (ajdaho markazidan). */
    private static double safe(Bot m, EnderDragon d, double angle) {
        for (double r = 7.5; r < 11; r += 0.1) {
            double x = d.getX() + Math.cos(angle) * r, z = d.getZ() + Math.sin(angle) * r;
            if (!danger(new AABB(x - 0.3, m.getY(), z - 0.3, x + 0.3, m.getY() + 1.8, z + 0.3), d)) return r + 0.2;
        }
        return 11;
    }

    private static Vec3 spot(Bot m, double x, double z, double angle, double r) {
        return new Vec3(x + Math.cos(angle) * r, m.getY(), z + Math.sin(angle) * r);
    }

    /** Qo'li yetgan qismini uradi: avval boshi (zarar to'liq), sakrab tushayotganda - kuchliroq zarba. */
    private static void hit(Bot m, EnderDragon d) {
        Vec3 eye = m.getEyePosition();
        EnderDragonPart part = null;
        double near = 2.95;
        for (EnderDragonPart p : d.getSubEntities()) {
            double q = Math.sqrt(p.getBoundingBox().distanceToSqr(eye));
            if (q >= 2.95) continue;
            if (p == d.head) q = 0;
            if (q < near) {
                near = q;
                part = p;
            }
        }
        if (part == null) return;
        m.getLookControl().setLookAt(part.getX(), part.getY() + part.getBbHeight() / 2, part.getZ());
        float ready = m.getAttackStrengthScale(0.5f);
        if (ready >= 0.55f && m.onGround()) m.hop = true;
        if (ready < 0.95f || m.onGround() && ready < 1 || !m.onGround() && m.fallDistance <= 0) return;
        if (m.isUsingItem()) m.stopUsingItem();
        m.getInventory().setSelectedSlot(0);
        m.setSprinting(false);
        m.attack(part);
        m.swing(InteractionHand.MAIN_HAND);
    }

    private static boolean clouded(ServerLevel lv, Vec3 p) {
        for (AreaEffectCloud c : lv.getEntitiesOfClass(AreaEffectCloud.class, new AABB(p, p).inflate(8, 6, 8))) {
            if (Math.hypot(c.getX() - p.x, c.getZ() - p.z) < c.getRadius() + 0.8) return true;
        }
        return false;
    }

    /** Ajdaho nafasi buluti ichida bo'lsa, eng yaqin chiqish nuqtasi. */
    private static Vec3 clouds(Bot m, ServerLevel lv) {
        for (AreaEffectCloud c : lv.getEntitiesOfClass(AreaEffectCloud.class, m.getBoundingBox().inflate(8, 4, 8))) {
            double dx = m.getX() - c.getX(), dz = m.getZ() - c.getZ(), h = Math.hypot(dx, dz);
            if (h > c.getRadius() + 0.9) continue;
            if (h < 0.1) {
                dx = 1;
                h = 1;
            }
            double k = (c.getRadius() + 2.5) / h;
            return new Vec3(c.getX() + dx * k, m.getY(), c.getZ() + dz * k);
        }
        return null;
    }

    /** Bulut chetidan eng oson yetiladigan joy: yaqin, yo'lida baland devor yo'q, boshqa bulut ham yo'q. */
    private static BlockPos refuge(Bot m, ServerLevel lv, Vec3 fog) {
        BlockPos best = BlockPos.containing(fog), f = Delver.feet(m);
        double low = Double.MAX_VALUE;
        for (int a = 0; a < 16; a++) {
            for (int r = 3; r <= 9; r += 2) {
                double dx = Math.cos(a * Math.PI / 8), dz = Math.sin(a * Math.PI / 8), cost = r;
                int y = f.getY();
                boolean land = true;
                for (int k = 1; k <= r && land; k++) {
                    BlockPos p = BlockPos.containing(m.getX() + dx * k, y, m.getZ() + dz * k);
                    int up = 0;
                    while (up < 5 && !(Delver.open(lv, p.above(up)) && Delver.open(lv, p.above(up + 1)))) up++;
                    if (up > 1) cost += 6 * up; // kovlash kerak
                    y += up;
                    int down = 0;
                    while (up == 0 && down < 5 && Delver.open(lv, p.below(down + 1))) down++;
                    if (down > 4) land = false;
                    y -= down;
                }
                BlockPos p = BlockPos.containing(m.getX() + dx * r, y, m.getZ() + dz * r);
                if (!land || cost >= low || clouded(lv, Vec3.atBottomCenterOf(p))) continue;
                low = cost;
                best = p;
            }
        }
        return best;
    }

    private static void won(Unit u, Bot m, ServerLevel lv, Runner.State s, long now) {
        if (s.finished < 0) {
            Runner.stage(u, s, "Ajdaho yengildi", now);
            s.finished = now;
            long sec = (now - s.started) / 20;
            ArmyHub.say(u.name + " [speedrun tugadi: " + sec / 60 + " daqiqa " + sec % 60 + " soniya]");
        }
        m.setTarget(null);
        if (now - s.finished < 220) return; // ajdaho parchalanib bo'lsin
        ArmyHub.finishRun(u, now);
    }
}
