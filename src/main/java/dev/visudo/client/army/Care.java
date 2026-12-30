package dev.visudo.client.army;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * Survival botining o'zini asrashi: moblar bilan jang qiladi, creeperdan qochadi, joni ozaysa atrofiga blok qo'yib yashirinadi,
 * ochiqsa ovqat yeydi yoki hayvon ovlaydi, halok bo'lsa tushib qolgan narsalarini olgani boradi.
 */
final class Care {
    /** Bir botning holati. */
    static final class State {
        long scanAt, ignoreUntil, foeSince, eatUntil, huntAt, shelterSince = -1, graveAt, lootSince;
        LivingEntity foe, prey;
        BlockPos grave;
        ResourceKey<Level> graveIn;
        int deaths;
        /** Yetib bo'lmagan dushmanlar: shu vaqtgacha e'tibor berilmaydi. */
        final java.util.Map<Integer, Long> shun = new java.util.HashMap<>();
        int foeId, foeTicks;
        boolean gasping;
        /** Suv bosgan g'orda yuza yo'q bo'lsa, toshga kirib berkinadigan havo cho'ntagi. */
        final Sink pocket = new Sink();
        long pocketAt = -999;
        /** Necha marta suv ostida nafasi tugayozgan. */
        int gasps, buriedTimes;
        long buriedAt = -999;
        int far, preyId, itemId;
        double closest;
        long itemSince;
        long blockUntil;
        BlockPos farFrom;
        long farAt = -9999, restAt;
        /** Yashirinishda: yana necha blok pastga kovlanadi; tonggacha o'tiradimi. */
        int depth;
        boolean untilDay, roaming;
        /** Shu vaqtgacha ovqatlanmaydi (ajdaho yonida). */
        long fastUntil;
        /** Shu vaqtgacha bu turdagi mob bilan {@link Runner} o'zi (maxsus usulda) jang qiladi. */
        long huntUntil;
        EntityType<?> hunted;
    }

    private static final int GRAVE_TIME = 5400;

    private Care() {
    }

    /** True - bot hozir o'zi bilan band, asosiy ish kutib turadi. */
    static boolean tick(Unit u, Bot m, ServerLevel lv, long now) {
        State s = u.care;
        u.sight.look(lv, m, 20, lv.dimension() == Level.OVERWORLD ? Sight.FAR : 128, now);
        if (now % 20 == 0 && now >= s.eatUntil) {
            arrange(m);
            Delver.tidy(m);
        }
        for (int y = 0; y <= 1; y++) { // o'tni o'chiradi (o'yinchi ham olovni urib o'chiradi)
            BlockPos p = Delver.feet(m).above(y);
            if (lv.getBlockState(p).is(net.minecraft.tags.BlockTags.FIRE)) lv.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        }
        if (m.isInWall()) { // ustiga qum yoki shag'al tushgan
            u.label = "Tosh orasidan chiqmoqda";
            m.stopUsingItem();
            s.eatUntil = 0;
            BlockPos head = BlockPos.containing(m.getEyePosition()), jam = null;
            if (!Delver.open(lv, head)) jam = head;
            for (Direction d : Direction.Plane.HORIZONTAL) { // boshining cheti qo'shni blokka kirib qolgan bo'lishi ham mumkin
                BlockPos side = BlockPos.containing(m.getX() + d.getStepX() * 0.32, m.getEyeY(), m.getZ() + d.getStepZ() * 0.32);
                if (jam == null && !Delver.open(lv, side)) jam = side;
            }
            if (now - s.buriedAt > 200) s.buriedTimes = 0;
            if (now - s.buriedAt > 5) s.buriedTimes++;
            s.buriedAt = now;
            m.getMoveControl().setWantedPosition(head.getX() + 0.5, m.getY(), head.getZ() + 0.5, 0.5);
            if (jam != null) Survivor.mine(u, u.wander, m, lv, jam, now, true);
            return true;
        }
        if (s.buriedTimes >= 3 && now - s.buriedAt < 40) { // ustidan qum to'kilyapti: ustun tugashini kutmay, ochiq tomonga chiqadi
            u.label = "Qum ostidan chiqmoqda";
            u.delver.pause();
            BlockPos f = Delver.feet(m);
            for (int k = 0; k < 4; k++) {
                BlockPos p = f.relative(Direction.from2DDataValue(k));
                if (!Delver.open(lv, p) || !Delver.open(lv, p.above()) || Delver.open(lv, p.below()) || lv.getBlockState(p.above(2)).getBlock() instanceof net.minecraft.world.level.block.FallingBlock) continue;
                m.getMoveControl().setWantedPosition(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 1.0);
                return true;
            }
        }
        if (now < s.eatUntil) {
            u.label = "Ovqatlanmoqda";
            pad(m, lv, now);
            if (!m.isUsingItem()) s.eatUntil = 0;
            LivingEntity near = now % 4 == 0 ? close(m, lv, 3.2) : null;
            if (near == null) return true;
            m.stopUsingItem(); // yoniga kelib qoldi: avval jang
            s.eatUntil = 0;
        }
        m.eating = false;
        if (m.isInLava()) return escape(u, m, lv);
        if (m.isUnderWater() && m.getAirSupply() < (u.run != null && u.run.sink.on ? -10 : 140) && !s.gasping) {
            if (u.run != null) u.run.sink.stop();
            s.gasping = true;
            s.gasps++;
        }
        if (s.gasping && breathe(u, m, lv, s)) return true;
        if (s.shelterSince >= 0 && !(s.foe != null && s.foe.getType() == EntityType.WITCH && s.foe.distanceTo(m) < 10)) return shelter(u, m, lv, s, now);
        if (m.tickCount - m.getLastHurtByMobTimestamp() < 60 && m.getLastHurtByMob() != null) pad(m, lv, now);
        LivingEntity foe = foe(u, m, lv, s, now);
        if (foe != null && foe.getType() == EntityType.WITCH) { // zahar va zarar iksiri devordan ham o'tadi: yashirinmaydi
            s.shelterSince = -1;
            if (m.getHealth() > 11 || foe.distanceTo(m) < 3) return fight(u, m, lv, foe, s, now);
            m.setTarget(null);
            u.delver.pause();
            m.dash = true;
            m.getMoveControl().setWantedPosition(m.getX() * 2 - foe.getX(), m.getY(), m.getZ() * 2 - foe.getZ(), 1.0);
            u.label = "Jodugardan qochmoqda";
            return true;
        }
        if (foe != null) {
            if (m.getHealth() <= (foe.getType() == EntityType.WITHER_SKELETON ? 11 : 8) && m.onGround() && Delver.blocks(m) >= 7 && (close(m, lv, 2.6) == null || m.getHealth() <= 7) && canHeal(m)) {
                m.setTarget(null);
                s.shelterSince = now;
                return true;
            }
            return fight(u, m, lv, foe, s, now);
        }
        m.guarding = false;
        if (m.getTarget() != null) m.setTarget(null); // ov davom etsa, ovchi shu tickda qayta belgilaydi
        int food = m.getFoodData().getFoodLevel();
        if (now >= s.fastUntil && (food <= 14 || food < 18 && m.getHealth() < 18 || food < 20 && m.getHealth() < 14) && eat(m, lv, s, now)) return true;
        if (food < 17 && pantry(m) < 12 && loot(u, m, lv, now, 6)) return true; // urushdan qolgan go'sht ham kerak
        if (rest(u, m, lv, s, now)) return true;
        if (s.grave != null && recover(u, m, lv, s, now)) return true;
        boolean top = lv.dimension() == Level.OVERWORLD && !Survivor.buried(lv, m);
        if (top && !night(lv) && pantry(m) < 30 && hunt(u, m, lv, now, food <= 16 && edible(m) < 0 ? 40 : 14)) return true; // yo'lida uchragan hayvon
        if (food > (top ? 16 : 13) || edible(m) >= 0) return false;
        if ((food <= 8 || top) && hunt(u, m, lv, now, 40)) return true;
        if (food > 6 || lv.dimension() != Level.OVERWORLD) return false;
        return roam(u, m, lv, s, now);
    }

    /** Yaqinda hayvon yo'q: aylanib yurmay, bir tomonga uzoqqa ketadi. */
    static boolean roam(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (now - s.farAt > 1000) {
            // o'sha tomonga qarab ketaveradi; ilgarilamay qolgan bo'lsa (dengiz, tog'), buriladi
            if (s.farFrom != null && Math.hypot(m.getX() - s.farFrom.getX(), m.getZ() - s.farFrom.getZ()) < 60 || now - s.farAt > 4000) s.far++;
            s.farFrom = m.blockPosition();
            s.farAt = now;
            double a = s.far * 2.4 + m.getId();
            u.wander.ex = m.getX() + Math.cos(a) * 180;
            u.wander.ez = m.getZ() + Math.sin(a) * 180;
            u.wander.hasExplore = true;
            u.wander.exploreSince = now;
        }
        Survivor.explore(u, u.wander, m, lv, now);
        u.label = "Ovqat qidirmoqda";
        return true;
    }

    static boolean night(ServerLevel lv) {
        return lv.dimension() == Level.OVERWORLD && lv.isDarkOutside();
    }

    /**
     * Joni kam bo'lsa, ishni davom ettirish o'rniga avval tiklanadi: ovqati bo'lsa yashirinib, bo'lmasa ov qilib. Qurolsiz holda
     * tunda yer ustida yurmaydi, tonggacha yashirinadi.
     */
    private static boolean rest(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.roaming) { // boshlagan ov: qorni to'yguncha davom etadi
            s.roaming = lv.dimension() == Level.OVERWORLD && edible(m) < 0 && m.getFoodData().getFoodLevel() < 18;
            if (s.roaming) return hunt(u, m, lv, now, 40) || roam(u, m, lv, s, now);
        }
        if (lv.dimension() == Level.END || !m.onGround()) return false;
        boolean dark = night(lv) && !Survivor.buried(lv, m), bare = dark && !Skills.owns(m, "stone_sword"), hurt = m.getHealth() <= 13;
        if (!hurt && !bare) return false;
        if (canHeal(m) || dark) {
            if (now < s.restAt) return false;
            s.untilDay = dark && !canHeal(m) || bare;
            s.shelterSince = now;
            s.depth = Delver.blocks(m) < 9 ? 2 : 0;
            return true;
        }
        if (Survivor.buried(lv, m) && m.getHealth() > 8 || lv.dimension() != Level.OVERWORLD) return false;
        s.roaming = true; // yemasa, joni tiklanmaydi
        return true;
    }

    /** Eng yaxshi asboblar tezkor qatorda tursin: qilich, cho'kich, bolta, belkurak; qalqon chap qo'lda. */
    static void arrange(Bot m) {
        String[] kinds = {"_sword", "_pickaxe", "_axe", "_shovel"};
        for (int k = 0; k < kinds.length; k++) {
            int best = -1, top = 0;
            for (int i = 0; i < 36; i++) {
                String p = Survivor.path(m.getInventory().getItem(i).getItem());
                int tier = p.endsWith(kinds[k]) ? rank(p) : 0;
                if (tier > top) {
                    top = tier;
                    best = i;
                }
            }
            if (best < 0 || best == k) continue;
            ItemStack a = m.getInventory().getItem(k);
            m.getInventory().setItem(k, m.getInventory().getItem(best));
            m.getInventory().setItem(best, a);
        }
        if (m.getOffhandItem().isEmpty()) {
            for (int i = 0; i < 36; i++) {
                if (!m.getInventory().getItem(i).is(Items.SHIELD)) continue;
                m.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, m.getInventory().removeItemNoUpdate(i));
                break;
            }
        }
    }

    private static int rank(String p) {
        String[] order = {"golden_", "wooden_", "stone_", "copper_", "iron_", "diamond_", "netherite_"};
        for (int i = 0; i < order.length; i++) if (p.startsWith(order[i])) return i + 1;
        return 0;
    }

    // ---- xavf ----

    private static boolean threat(LivingEntity e, Bot m) {
        if (!(e instanceof Mob mob) || !e.isAlive()) return false;
        EntityType<?> t = e.getType();
        if (t == EntityType.GHAST || t == EntityType.ENDER_DRAGON) return false; // havoda: qilich yetmaydi
        if (mob.getTarget() == m) return true;
        return t.getCategory() == MobCategory.MONSTER && t != EntityType.ENDERMAN && t != EntityType.ZOMBIFIED_PIGLIN && t != EntityType.PIGLIN && t != EntityType.WARDEN;
    }

    private static LivingEntity foe(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.foe != null && (!s.foe.isAlive() || s.foe.isRemoved() || s.foe.distanceToSqr(m) > 24 * 24)) s.foe = null;
        if (now < s.scanAt) return s.foe;
        s.scanAt = now + 5;
        boolean rest = now < s.ignoreUntil; // uzoqdagisi e'tiborsiz, yoniga kelgani emas
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        boolean hell = lv.dimension() != Level.OVERWORLD;
        for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(16), x -> threat(x, m))) {
            double d = e.distanceTo(m);
            boolean aims = e instanceof Mob mob && mob.getTarget() == m;
            if (rest && d > 3.5) continue;
            if (s.shun.getOrDefault(e.getId(), 0L) > now && !(m.getLastHurtByMob() == e && m.tickCount - m.getLastHurtByMobTimestamp() < 40)) continue;
            if (d > (aims ? 16 : 7) || (d > 2.5 && !m.hasLineOfSight(e))) continue;
            if (now < s.huntUntil && e.getType() == s.hunted) continue;
            // Netherda va Endda uzoqdagi mobning orqasidan quvilmaydi: atrof jar va lava
            if (hell && (d > 9 || d > 4 && Math.abs(e.getY() - m.getY()) > 2.5)) continue;
            if (Math.abs(e.getY() - m.getY()) > 5 && d > 5 && !m.isUsingItem() && !aims) continue;
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        if (best != s.foe) s.foeSince = now;
        s.foe = best;
        return best;
    }

    /** Eng yaqin, {@code r} blok ichidagi dushman (devor ortidagisi hisobga olinmaydi). */
    private static LivingEntity close(Bot m, ServerLevel lv, double r) {
        LivingEntity best = null;
        for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(r), x -> threat(x, m))) {
            if (e.distanceTo(m) <= r + 0.4 && m.hasLineOfSight(e) && (best == null || e.distanceToSqr(m) < best.distanceToSqr(m))) best = e;
        }
        return best;
    }

    private static boolean fight(Unit u, Bot m, ServerLevel lv, LivingEntity foe, State s, long now) {
        if (s.foeId != foe.getId()) {
            s.foeId = foe.getId();
            s.foeTicks = 0;
        }
        if (++s.foeTicks > 400) { // yetib bo'lmayapti (daraxt tepasida, jar ortida, uchib yuribdi)
            s.foeTicks = 0;
            if (s.shun.size() > 40) s.shun.clear();
            s.shun.put(foe.getId(), now + 1200);
            s.foe = null;
            m.setTarget(null);
            return false;
        }
        if (now - s.foeSince > 300) {
            s.ignoreUntil = now + 200;
            s.foe = null;
            m.setTarget(null);
            return false;
        }
        u.delver.pause();
        m.guarding = false;
        pad(m, lv, now);
        if (foe instanceof Creeper c && c.getSwellDir() > 0 && m.distanceTo(c) < 6) {
            m.setTarget(null);
            m.getNavigation().stop();
            if (m.getOffhandItem().is(Items.SHIELD) && !m.getCooldowns().isOnCooldown(m.getOffhandItem())) { // qalqon portlashni ham to'sadi
                m.guarding = true;
                m.getMoveControl().halt();
                m.getLookControl().setLookAt(c.getX(), c.getEyeY(), c.getZ());
                if (!m.isUsingItem()) m.gameMode.useItem(m, lv, m.getOffhandItem(), InteractionHand.OFF_HAND);
                u.label = "Qalqon bilan to'smoqda";
                return true;
            }
            m.dash = true;
            m.getMoveControl().setWantedPosition(m.getX() * 2 - c.getX(), m.getY(), m.getZ() * 2 - c.getZ(), 1.0);
            u.label = "Portlashdan qochmoqda";
            return true;
        }
        u.label = "Jang qilmoqda";
        double d = m.distanceTo(foe);
        // kamonchi yoyini tortib bo'lay deganda qalqonni ko'taradi, orasida esa yugurib yaqinlashadi
        if (d > 3 && foe.isUsingItem() && foe.getTicksUsingItem() >= 11 && foe.getMainHandItem().getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem) s.blockUntil = now + 8;
        if (now < s.blockUntil && d > 3 && m.getOffhandItem().is(Items.SHIELD) && !m.getCooldowns().isOnCooldown(m.getOffhandItem())) {
            m.setTarget(null);
            Runner.block(m, lv, foe);
            return true;
        }
        m.setTarget(foe);
        return true;
    }

    private static boolean escape(Unit u, Bot m, ServerLevel lv) {
        u.label = "Lavadan chiqmoqda";
        m.setTarget(null);
        BlockPos f = Delver.feet(m), best = null;
        int bucket = lv.dimension() == Level.NETHER ? -1 : m.slotOf(Items.WATER_BUCKET);
        if (bucket >= 0) { // oyog'i ostiga suv quyadi: olov o'chadi, atrofdagi lava toshga aylanadi
            m.stopUsingItem();
            m.getInventory().setSelectedSlot(bucket);
            m.setXRot(90);
            m.gameMode.useItem(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND);
            m.swing(InteractionHand.MAIN_HAND);
        }
        if (m.tickCount % 2 == 0) { // tor joyda: oqib kelayotgan lava yo'lini to'sadi, ostidagisi o'zi qurib qoladi
            for (int y = 2; y >= 0; y--) {
                for (Direction d : Direction.values()) {
                    BlockPos p = f.above(y).relative(d);
                    if (d == Direction.DOWN || p.getX() == f.getX() && p.getZ() == f.getZ() && y < 2) continue;
                    if (lv.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA) && Survivor.exposedSides(lv, p) < 5 && Delver.put(m, lv, p)) return true;
                }
            }
        }
        for (BlockPos p : BlockPos.betweenClosed(f.offset(-4, -1, -4), f.offset(4, 3, 4))) {
            if (Worker.standable(lv, p) && lv.getFluidState(p).isEmpty() && (best == null || p.distSqr(f) < best.distSqr(f))) best = p.immutable();
        }
        if (best != null) {
            m.getMoveControl().setWantedPosition(best.getX() + 0.5, m.getY() + 1, best.getZ() + 0.5, 1.0);
        } else { // lava dengizi: yuzasiga blok qo'yib, ustiga chiqadi
            for (int y = 0; y <= 2; y++) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos p = f.above(y).relative(d);
                    if (lv.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA) && lv.getBlockState(p.above()).isAir() && Delver.put(m, lv, p)) return true;
                }
            }
        }
        m.setJumping(true);
        m.hop = true;
        return true;
    }

    /** Havosi tugayapti: eng yaqin havoli katakka suzadi, yo'q bo'lsa tepaga kovlaydi. */
    private static boolean breathe(Unit u, Bot m, ServerLevel lv, State s) {
        if (!m.isUnderWater() && m.getAirSupply() > 250) {
            s.gasping = false;
            return false;
        }
        u.label = "Nafas olmoqda";
        u.delver.pause();
        m.setTarget(null);
        long now = lv.getServer().getTickCount();
        if (s.pocket.on) {
            if (s.pocket.tick(u, m, lv, now)) return true;
            u.delver.reset();
            s.pocketAt = now;
        }
        if (!m.isUnderWater()) { // boshi suvdan tashqarida: nafasi to'lguncha turadi
            m.getMoveControl().halt();
            m.setJumping(m.isInWater());
            m.hop = m.isInWater();
            return true;
        }
        BlockPos head = BlockPos.containing(m.getEyePosition()), best = null;
        double near = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(head.offset(-6, -2, -6), head.offset(6, 24, 6))) {
            if (!lv.getBlockState(p).isAir()) continue;
            double d = Math.hypot(p.getX() - head.getX(), p.getZ() - head.getZ()) * 1.5 + Math.abs(p.getY() - head.getY());
            if (d >= near) continue;
            boolean clear = true; // o'sha katakkacha suv yoki havo
            for (double k = 0.1; k < 1 && clear; k += 0.1) {
                clear = Delver.open(lv, BlockPos.containing(m.getX() + (p.getX() + 0.5 - m.getX()) * k, m.getEyeY() + (p.getY() + 0.5 - m.getEyeY()) * k, m.getZ() + (p.getZ() + 0.5 - m.getZ()) * k));
            }
            if (!clear) continue;
            near = d;
            best = p.immutable();
        }
        if (best == null && now - s.pocketAt > 100 && m.getAirSupply() > 40 && !Sink.surface(lv, m)) {
            s.pocket.start(m, true);
            return true;
        }
        if (best != null) m.getMoveControl().setWantedPosition(best.getX() + 0.5, best.getY() + 1, best.getZ() + 0.5, 1.0);
        else if (!Delver.open(lv, head.above())) Survivor.mine(u, u.wander, m, lv, head.above(), now, true);
        else m.getMoveControl().setWantedPosition(m.getX(), m.getY() + 3, m.getZ() + 0.01, 0.1); // tik yuqoriga suzadi
        m.setJumping(true);
        return true;
    }

    /** To'rt tomoni va tepasiga blok qo'yib, joni tiklanguncha ichida o'tiradi. Bloklarni keyin o'zi kovlab chiqadi. */
    private static boolean shelter(Unit u, Bot m, ServerLevel lv, State s, long now) {
        u.label = "Yashirinib, davolanmoqda";
        if (lv.dimension() == Level.END && !lv.getEntitiesOfClass(net.minecraft.world.entity.AreaEffectCloud.class, m.getBoundingBox()).isEmpty()) {
            s.shelterSince = -1; // ajdaho bulutidan blok saqlamaydi
            return false;
        }
        if (m.isUnderWater() || m.isInWater() && !m.onGround()) { // suvda o'ziga quti qursa, cho'kib ketadi
            s.shelterSince = -1;
            s.untilDay = false;
            s.restAt = now + 200;
            return false;
        }
        m.setTarget(null);
        m.getNavigation().stop();
        m.getMoveControl().halt();
        BlockPos f = Delver.feet(m);
        LivingEntity near = close(m, lv, 2.9);
        if (near != null && !(near instanceof Creeper)) Runner.strike(m, near); // yopib ulgurmagan bo'lsa, uradi
        if (s.depth > 0) { // blok yetarli emas: yerga kirib oladi
            BlockPos b = f.below();
            boolean bad = Delver.open(lv, b) || Delver.open(lv, b.below()) || !Delver.natural(lv.getBlockState(b)) || Survivor.lavaNear(lv, b) || !lv.getFluidState(f).isEmpty();
            if (!m.onGround()) return true;
            int r = bad ? Survivor.FAIL : Survivor.mine(u, u.wander, m, lv, b, now, true);
            if (r == Survivor.FAIL) s.depth = 0;
            else if (r == Survivor.DONE) s.depth--;
            return true;
        }
        if (now % 2 == 0) {
            LivingEntity shooter = m.getLastHurtByMob() != null && m.getLastHurtByMob().isAlive() ? m.getLastHurtByMob() : near;
            if (shooter != null) { // avval o'q kelayotgan tomon yopiladi
                Direction d = Direction.getApproximateNearest(shooter.getX() - m.getX(), 0, shooter.getZ() - m.getZ());
                for (int y = 1; y >= 0; y--) if (Delver.open(lv, f.above(y).relative(d)) && Delver.put(m, lv, f.above(y).relative(d))) return true;
            }
            for (int y = 0; y <= 2; y++) {
                for (Direction d : y == 2 ? new Direction[] {Direction.UP} : new Direction[] {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
                    BlockPos p = y == 2 ? f.above(2) : f.above(y).relative(d);
                    if (Delver.open(lv, p) && Delver.put(m, lv, p)) return true;
                }
            }
        }
        int food = m.getFoodData().getFoodLevel();
        if (near == null && food < 20 && now - s.shelterSince > 20 && eat(m, lv, s, now)) return true;
        boolean heals = food >= 18 || m.getHealth() < 1;
        long in = now - s.shelterSince;
        s.scanAt = 0;
        boolean over = s.untilDay ? !lv.isDarkOutside() && in > 60 || in > 12000 : m.getHealth() >= 17 || in > 1600 || (in > 120 && !heals && edible(m) < 0);
        if (over) {
            s.untilDay = false;
            s.depth = 0;
            s.restAt = now + (m.getHealth() < 14 ? 600 : 0);
            s.shelterSince = -1;
            s.foe = null;
            s.ignoreUntil = m.getHealth() < 10 ? now + 100 : 0;
        }
        return true;
    }

    /** Yashirinishdan keyin o'z qutisida qolgan bo'lsa, {@code toX, toZ} tomondagi devorini buzib chiqadi. True - hali buzmoqda. */
    static boolean unbox(Unit u, Bot m, ServerLevel lv, double toX, double toZ, long now) {
        BlockPos f = Delver.feet(m);
        boolean top = Delver.open(lv, f.above(2));
        for (Direction d : Direction.Plane.HORIZONTAL) { // ochiq yoki sakrab chiqadigan bir blokli pog'ona
            if (Delver.open(lv, f.above().relative(d)) && (Delver.open(lv, f.relative(d)) || top && Delver.open(lv, f.above(2).relative(d)))) return false;
        }
        Direction d = Direction.getApproximateNearest(toX - m.getX(), 0, toZ - m.getZ());
        for (int y = 1; y >= 0; y--) {
            BlockPos p = f.above(y).relative(d);
            if (Delver.open(lv, p)) continue;
            u.label = "Panadan chiqmoqda";
            m.getMoveControl().halt();
            return Survivor.mine(u, u.wander, m, lv, p, now, true) != Survivor.FAIL;
        }
        return false;
    }

    // ---- ovqat ----

    private static int value(ItemStack s) {
        var f = s.get(DataComponents.FOOD);
        if (f == null || s.is(Items.PUFFERFISH) || s.is(Items.POISONOUS_POTATO) || s.is(Items.SPIDER_EYE) || s.is(Items.CHORUS_FRUIT) || s.is(Items.SUSPICIOUS_STEW)
            || s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)) return 0;
        if (s.is(Items.ROTTEN_FLESH) || s.is(Items.CHICKEN)) return 1;
        return 1 + f.nutrition();
    }

    /** Yashirinishdan foyda bormi: qorni to'q yoki yeydigan narsasi bor. */
    static boolean canHeal(Bot m) {
        return m.getFoodData().getFoodLevel() >= 18 || edible(m) >= 0;
    }

    /** Eng to'yimli ovqat turgan katak, yo'q bo'lsa -1. */
    private static int edible(Bot m) {
        int best = -1, top = 0;
        for (int i = 0; i < 36; i++) {
            int v = value(m.getInventory().getItem(i));
            if (v > top) {
                top = v;
                best = i;
            }
        }
        return best;
    }

    /** Sumkadagi ovqat necha ochlik birligini yopadi. */
    static int pantry(Bot m) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            if (value(s) > 1) n += (value(s) - 1) * s.getCount();
        }
        return n;
    }

    private static boolean eat(Bot m, ServerLevel lv, State s, long now) {
        int i = edible(m);
        if (i < 0) return false;
        if (i > 8) {
            ItemStack a = m.getInventory().getItem(i);
            m.getInventory().setItem(i, m.getInventory().getItem(8));
            m.getInventory().setItem(8, a);
            i = 8;
        }
        m.getInventory().setSelectedSlot(i);
        if (m.isUsingItem()) m.stopUsingItem(); // qalqon ko'tarilgan bo'lsa, ovqat boshlanmaydi
        m.eating = true;
        m.setTarget(null); // jang quroli qo'ldagi ovqatni almashtirib qo'ymasin
        m.getNavigation().stop();
        m.gameMode.useItem(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND);
        s.eatUntil = now + 45;
        return true;
    }

    /** Eng yaqin hayvonni ovlaydi va go'shtini oladi. False - atrofda hayvon yo'q. */
    static boolean hunt(Unit u, Bot m, ServerLevel lv, long now, double r) {
        State s = u.care;
        if (loot(u, m, lv, now, 9)) return true;
        if (s.prey != null && (!s.prey.isAlive() || s.prey.distanceTo(m) > r + 16)) {
            s.prey = null;
            m.setTarget(null);
        }
        if (s.prey == null) {
            if (now < s.huntAt) return false;
            s.huntAt = now + 60;
            for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(r, 14, r), e -> meat(e) && s.shun.getOrDefault(e.getId(), 0L) < now)) {
                if ((s.prey == null || e.distanceToSqr(m) < s.prey.distanceToSqr(m)) && Sight.notices(m, e, 64)) s.prey = e;
            }
            if (s.prey == null) return false;
            s.lootSince = now;
            s.closest = 999;
        }
        double left = s.prey.distanceTo(m);
        if (left < s.closest - 1 || s.preyId != s.prey.getId()) { // yaqinlashyapti
            s.preyId = s.prey.getId();
            s.closest = left;
            s.lootSince = now;
        }
        if (now - s.lootSince > 240) { // yetib bo'lmadi: boshqasini izlaydi
            s.shun.put(s.prey.getId(), now + 6000);
            s.prey = null;
            m.setTarget(null);
            s.huntAt = 0;
            return false;
        }
        u.label = "Ovqat uchun ov qilmoqda";
        u.delver.pause();
        m.setTarget(s.prey);
        return true;
    }

    private static boolean meat(LivingEntity e) {
        EntityType<?> t = e.getType();
        return e.isAlive() && !e.isBaby() && !e.hasCustomName() && !(e instanceof Mob mob && mob.isLeashed())
            && (t == EntityType.COW || t == EntityType.PIG || t == EntityType.SHEEP || t == EntityType.CHICKEN || t == EntityType.RABBIT || t == EntityType.MOOSHROOM || t == EntityType.HOGLIN);
    }

    /** Yaqinda yotgan narsalar ustiga borib oladi. */
    static boolean loot(Unit u, Bot m, ServerLevel lv, long now, double r) {
        ItemEntity best = null;
        if (m.getInventory().getFreeSlot() < 0) return false;
        boolean rich = Delver.blocks(m) > 128, starving = pantry(m) < 12 && m.getInventory().countItem(Items.ROTTEN_FLESH) < 10;
        for (ItemEntity e : lv.getEntitiesOfClass(ItemEntity.class, m.getBoundingBox().inflate(r, 3, r), x -> x.isAlive() && x.tickCount < 500 && x.onGround() && u.care.shun.getOrDefault(x.getId(), 0L) < now && (starving || !x.getItem().is(Items.ROTTEN_FLESH)) && !Delver.junk(x.getItem()) && !(rich && Delver.FILLER.contains(x.getItem().getItem())))) {
            if (best == null || e.distanceToSqr(m) < best.distanceToSqr(m)) best = e;
        }
        if (best == null) return false;
        if (u.care.itemId != best.getId()) {
            u.care.itemId = best.getId();
            u.care.itemSince = now;
        }
        if (now - u.care.itemSince > 120) { // yetib bo'lmayapti
            u.care.shun.put(best.getId(), now + 6000);
            return false;
        }
        m.setTarget(null);
        u.label = "Narsalarni yig'moqda";
        if (best.distanceTo(m) < 2.2) m.getMoveControl().setWantedPosition(best.getX(), best.getY(), best.getZ(), 1.0);
        else Pilot.navTo(u, m, lv, best.getX(), best.getY(), best.getZ(), now);
        return true;
    }

    // ---- o'limdan keyin ----

    static void died(Unit u, Bot m, long now) {
        State s = u.care;
        s.deaths++;
        u.run.stocked = u.run.fed = false;
        u.run.foodUntil = 0;
        s.grave = m.blockPosition();
        s.graveIn = m.level().dimension();
        // lavada narsalar yonib ketadi, bo'sh sumka uchun esa qaytish shart emas
        if (m.isInLava() || m.level() instanceof ServerLevel lv && (lv.getFluidState(s.grave).is(net.minecraft.tags.FluidTags.LAVA) || Survivor.lavaNear(lv, s.grave)) || !worth(m)) s.grave = null;
        s.graveAt = now;
        s.foe = s.prey = null;
        s.shelterSince = -1;
        s.eatUntil = 0;
    }

    private static boolean worth(Bot m) {
        for (int i = 0; i < m.getInventory().getContainerSize(); i++) {
            int r = rank(Survivor.path(m.getInventory().getItem(i).getItem()));
            if (r >= 4) return true;
        }
        return false;
    }

    /** Netherda yoki g'orda jar yo lava ustida jang qilsa, atrofiga blok to'shaydi: zarbadan uchib tushib ketmaydi. */
    static void pad(Bot m, ServerLevel lv, long now) {
        if (lv.dimension() == Level.END || now % 2 != 0 || !m.onGround() || Delver.blocks(m) < 10 || lv.dimension() == Level.OVERWORLD && !Survivor.buried(lv, m)) return;
        BlockPos f = Delver.feet(m).below(), best = null;
        for (BlockPos p : BlockPos.betweenClosed(f.offset(-2, 0, -2), f.offset(2, 0, 2))) {
            if (!Delver.open(lv, p) || best != null && p.distSqr(f) >= best.distSqr(f)) continue;
            boolean deep = true;
            for (int i = 1; i <= 3 && deep; i++) deep = Delver.open(lv, p.below(i));
            if (deep || lv.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA) || lv.getFluidState(p.below()).is(net.minecraft.tags.FluidTags.LAVA)) best = p.immutable();
        }
        if (best != null) Delver.put(m, lv, best);
    }

    private static boolean recover(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (now - s.graveAt > GRAVE_TIME || lv.dimension() != s.graveIn) {
            if (now - s.graveAt > GRAVE_TIME) s.grave = null;
            return false;
        }
        u.label = "Tushib qolgan narsalarini olgani bormoqda";
        int r = u.delver.go(u, m, lv, s.grave, 2, now);
        if (r == Delver.WORKING) return true;
        if (r == Delver.DONE && loot(u, m, lv, now, 7)) return true;
        s.grave = null;
        u.delver.reset();
        return false;
    }
}
