package dev.visudo.client.army;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Speedrun: noldan boshlab ajdahogacha. Bosqich har tickda botning qayerdaligi va sumkasiga qarab tanlanadi, shuning uchun
 * halok bo'lsa yoki narsasi yo'qolsa, kerakli bosqichdan davom etadi. Hech bir joyni oldindan bilmaydi: ruda, lava va qal'ani
 * ko'zi bilan topadi ({@link Sight}), strongholdni esa ender ko'zini otib, uchgan tomonidan hisoblaydi.
 */
final class Runner {
    /** Nether'ga chiqishdan oldin kerak bo'ladigan narsalar, yasash tartibida. */
    private static final List<String> KIT = List.of("wooden_pickaxe", "stone_pickaxe", "stone_sword", "stone_axe", "shield", "iron_pickaxe", "bucket*2", "iron_sword", "iron_chestplate",
        "flint_and_steel", "stone_pickaxe*2");
    /** Qolgan zirh: maxsus izlanmaydi, yo'lda ko'rgan temiri yetsa yasaladi. */
    private static final java.util.Map<String, Integer> SPARE_IRON = java.util.Map.of("iron_leggings", 7, "iron_helmet", 5, "iron_boots", 4, "iron_pickaxe*2", 3);
    /** Nether bo'ylab yurish balandligi: lava dengizidan ancha yuqori. */
    private static final int TRAVEL_Y = 68;
    static final int EYES = 12, FOOD = 40;
    /** Stronghold izlashda otiladigan ko'zlar uchun zaxira: beshtadan bittasi sinadi. */
    private static final int SPARE = 2;
    /** Nether inshootlari har 27x27 chunkli bo'lakda bittadan: yo qal'a, yo bastion (hamma o'yinchi biladigan qoida). */
    private static final int REGION = 27 * 16;
    /** Netherga kirishdan oldin yig'iladigan ovqat (ochlik birligida). */
    private static final int SUPPLY = 80;

    /** Bitta yuguruvchining xotirasi; halok bo'lganda ham saqlanadi. */
    static final class State {
        long started = -1, finished = -1, waitUntil, stageAt;
        String stage = "";
        final List<String> splits = new ArrayList<>();
        BlockPos portal, netherSide, pour, frame, goal, throne, room, rock, post;
        net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal;
        long postSince, trapSince;
        boolean falling, wide;
        int closer, probes, trapId = -1;
        /** End portalida nechta ramka hali ko'zsiz. */
        int missing = EYES;
        final java.util.Set<Integer> skip = new java.util.HashSet<>();
        Direction side;
        net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase<?> phase;
        long phaseAt;
        BlockPos fortress, forest, stronghold;
        int tries, built;
        /** Nether bo'laklari: ko'rib chiqilganlari va hozir borayotgani. */
        final java.util.Set<Long> swept = new java.util.HashSet<>();
        BlockPos sweep;
        /** Hozir borayotgan bo'lak siddan hisoblanganmi. */
        boolean mapped;
        /** Siddan hisoblangan, lekin topilmagan strongholdlar. */
        final java.util.Set<Long> empty = new java.util.HashSet<>();
        boolean charted;
        /** Siddan hisoblangan portal xonasi va blaze spawneri. */
        BlockPos hall, lair;
        /** Stronghold suv ostida bo'lsa: kovlab tushishni boshlaydigan quruq joy. */
        BlockPos shore;
        boolean landed;
        long hallAt, sinkAt, refugeAt;
        /** Ajdaho bulutidan chiqib boradigan joy. */
        BlockPos refuge;
        /** Ajdaho jangida chuqurga tushib qolganini bilish va undan chiqish. */
        BlockPos free;
        Vec3 still;
        long stillSince, freeUntil;
        final Sink sink = new Sink();
        /** Ender ko'zi: otilgan joylar va uchgan tomonlari (x, z, dx, dz), hozir uchayotgani, keyingi otish joyi. */
        final List<double[]> throwsAt = new ArrayList<>();
        net.minecraft.world.entity.projectile.EyeOfEnder eye;
        Vec3 from, last;
        BlockPos next;
        long eyeUntil;
        boolean seeking, inside, counted;
        int gasps;
        /** Lava ko'li va portal qolipidagi suv. */
        BlockPos lake, wet, cell;
        /** Strongholdning ko'rgan devori: shundan keyin ichini kezadi. */
        BlockPos wall;
        long enteredAt;
        boolean stocked, quarry, fed, hungry;
        long quarryAt;
        final java.util.Set<String> seen = new java.util.HashSet<>();
        long foodUntil;
        BlockPos mark, nudge;
        int markSum;
        long markAt, nudgeUntil;
        /** Oddiy olamdagi portal; Nether tomonidagisi {@code portal} ga vaqtincha yoziladi. */
        BlockPos overPortal;
    }

    private Runner() {
    }

    static void tick(Unit u, Bot m, ServerLevel lv, long now) {
        State s = u.run;
        if (s.started < 0) s.started = now;
        if (Care.tick(u, m, lv, now)) return;
        if (now < s.waitUntil) return;
        if ((lv.dimension() != Level.END || s.crystal != null) && stalled(u, m, lv, s, now)) return; // ajdahoni bir joyda kutish - qotib qolish emas
        if (lv.dimension() == Level.NETHER) nether(u, m, lv, s, now);
        else if (lv.dimension() == Level.END) Dragon.tick(u, m, lv, s, now);
        else overworld(u, m, lv, s, now);
    }

    /** Bir joyda natijasiz qolib ketsa (o'yin dunyosi har xil bo'ladi), chetga chiqib, hammasini boshidan o'ylaydi. */
    private static boolean stalled(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.nudge != null) {
            if (now < s.nudgeUntil && u.delver.go(u, m, lv, s.nudge, 2, now) == Delver.WORKING) return true;
            s.nudge = null;
            u.delver.reset();
        }
        if (now < s.markAt) return false;
        int sum = 0;
        for (int i = 0; i < 36; i++) sum += m.getInventory().getItem(i).getCount() * (31 + i);
        boolean same = s.mark != null && s.mark.distManhattan(m.blockPosition()) < 5 && s.markSum == sum && !lv.getBlockState(Delver.feet(m)).is(Blocks.NETHER_PORTAL);
        s.mark = m.blockPosition();
        s.markSum = sum;
        s.markAt = now + 500;
        if (!same) return false;
        double a = s.tries++ * 2.4;
        if (lv.dimension() == Level.END) a = Math.atan2(-m.getZ(), -m.getX()) + (s.tries % 3 - 1) * 0.7; // bo'shliqqa emas, orol markaziga
        s.nudge = m.blockPosition().offset((int) (Math.cos(a) * 14), s.tries % 3 - 1, (int) (Math.sin(a) * 14));
        s.nudgeUntil = now + 400;
        s.goal = s.frame = s.pour = s.lake = null;
        s.built = 0;
        s.quarry = false;
        u.scout.reset();
        u.trip = null;
        u.wander.bad.clear();
        u.delver.reset();
        return true;
    }

    /** Bosqich almashganini yozib qo'yadi (speedrun vaqtlari). */
    static void stage(Unit u, State s, String name, long now) {
        u.label = name;
        if (name.equals(s.stage)) return;
        s.stage = name;
        s.stageAt = now;
        if (!s.seen.add(name)) return; // vaqtlar jadvaliga har bosqich bir marta kiradi
        long sec = (now - s.started) / 20;
        String line = String.format(java.util.Locale.ROOT, "%d:%02d %s", sec / 60, sec % 60, name);
        s.splits.add(line);
        ArmyHub.say(u.name + " [speedrun " + line + "]");
    }

    static int count(Bot m, Item i) {
        return m.getInventory().countItem(i);
    }

    /** Ko'z yasashga yetadigan narsalar bormi. */
    static int eyes(Bot m) {
        return count(m, Items.ENDER_EYE);
    }

    static int powder(Bot m) {
        return count(m, Items.BLAZE_ROD) * 2 + count(m, Items.BLAZE_POWDER);
    }

    /** Portal uchun yana nechta ko'z yetishmaydi (ramkalarga qo'yilganlari hisobga olingan). */
    private static int need(Bot m, State s) {
        return Math.max(0, s.missing + (s.room == null ? SPARE : 0) - eyes(m));
    }

    private static boolean readyForEnd(Bot m, State s) {
        return Math.min(count(m, Items.ENDER_PEARL), powder(m)) >= need(m, s);
    }

    // ---- oddiy olam ----

    private static void overworld(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.overPortal != null) { // hozirgina Netherdan chiqdi: o'yin boshqa joyda yangi portal ochgan bo'lishi ham mumkin
            BlockPos f = Delver.feet(m);
            s.portal = lv.getBlockState(f).is(Blocks.NETHER_PORTAL) ? f : s.overPortal;
            s.overPortal = null;
        }
        if (s.hungry) s.hungry = s.stocked = s.fed = false;
        if (!s.seeking && readyForEnd(m, s)) s.seeking = true;
        if (s.seeking) { // ko'z yetmay qolsa (sinsa, yo'qolsa), yana Netherga
            Stronghold.craftEyes(m, lv);
            if (s.eye == null && now > s.eyeUntil && (s.counted ? eyes(m) < s.missing : eyes(m) < 6)) s.seeking = false;
        }
        if (s.seeking && packed(m)) {
            Stronghold.stronghold(u, m, lv, s, now);
            return;
        }
        boolean graveInNether = u.care.grave != null && u.care.graveIn == Level.NETHER && now - u.care.graveAt < 4500;
        if (s.portal != null && (graveInNether || packed(m)) && lv.getBlockState(s.portal).is(Blocks.NETHER_PORTAL) || s.portal != null && !lv.hasChunkAt(s.portal) && (graveInNether || packed(m))) {
            if (!graveInNether && (u.trip != null || Skills.raw(u, m, now) != null)) { // go'shtni pishirib oladi
                stage(u, s, "Jihoz yasamoqda", now);
                Skills.climb(u, m, lv, now, KIT);
                return;
            }
            if (!graveInNether && Care.pantry(m) < 12 && !s.fed) { // Netherda ovqat yo'q
                if (s.stocked && s.foodUntil == 0) s.stocked = false;
                forage(u, m, lv, s, now);
                if (s.stocked) s.fed = true;
                return;
            }
            stage(u, s, "Nether portaliga bormoqda", now);
            enter(u, m, lv, s, now);
            return;
        }
        if (!Skills.owns(m, "iron_pickaxe") || !Skills.owns(m, "flint_and_steel") || !Skills.owns(m, "iron_sword") || !Skills.owns(m, "bucket*2") || s.portal == null && !Skills.owns(m, "stone_pickaxe*2")) {
            // tosh asbob bilan ovqat ham g'amlanadi: g'or uzoq davom etadi
            if (Skills.owns(m, "stone_sword") && u.trip == null && !Survivor.buried(lv, m) && !Care.night(lv) && Care.pantry(m) < FOOD && !s.stocked) {
                forage(u, m, lv, s, now);
                return;
            }
            stage(u, s, "Jihoz yasamoqda", now);
            Skills.climb(u, m, lv, now, KIT);
            return;
        }
        if (Skills.owns(m, "shield") && !Skills.climb(u, m, lv, now, KIT) && u.trip != null) { // yo'l-yo'lakay qolgan zirh
            stage(u, s, "Jihoz yasamoqda", now);
            return;
        }
        String spare = null;
        if (u.trip == null) {
            int iron = count(m, Items.RAW_IRON) + count(m, Items.IRON_INGOT);
            for (var e : SPARE_IRON.entrySet()) if (iron >= e.getValue() && !Skills.owns(m, e.getKey()) && u.postponed.getOrDefault(e.getKey(), 0L) <= now) spare = e.getKey();
        } else {
            spare = u.tripFor;
        }
        if (spare != null) {
            stage(u, s, "Jihoz yasamoqda", now);
            Skills.climb(u, m, lv, now, List.of(spare));
            return;
        }
        // Netherda hayvon kam: portal qurishga yer ostiga tushishdan oldin ovqat g'amlab oladi
        if (s.portal == null && s.frame == null && s.lake == null && !s.fed && Care.pantry(m) < SUPPLY && !Survivor.buried(lv, m) && !Care.night(lv)) {
            if (s.stocked && s.foodUntil == 0) s.stocked = false;
            forage(u, m, lv, s, now);
            if (s.stocked || Care.pantry(m) >= SUPPLY) s.fed = true;
            return;
        }
        portal(u, m, lv, s, now);
    }

    private static void forage(Unit u, Bot m, ServerLevel lv, State s, long now) {
        stage(u, s, "Ovqat g'amlamoqda", now);
        if (s.foodUntil == 0) s.foodUntil = now + (Skills.owns(m, "iron_sword") ? 6000 : 4800);
        if (now > s.foodUntil) {
            s.stocked = true;
            s.foodUntil = 0;
        }
        if (Care.hunt(u, m, lv, now, 48)) return;
        Care.roam(u, m, lv, u.care, now);
        u.label = s.stage;
    }

    private static boolean packed(Bot m) {
        return Skills.owns(m, "iron_sword") && Skills.owns(m, "iron_pickaxe") && Skills.owns(m, "flint_and_steel");
    }

    // ---- obsidian va portal ----

    private static boolean pool(ServerLevel lv, BlockPos p) {
        return lv.getFluidState(p).isSource() && lv.getBlockState(p.above()).isAir();
    }

    /** Kichkina ko'lmak emas: atrofida ham lava bor. */
    private static boolean lake(ServerLevel lv, BlockPos p) {
        int n = 0;
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) if (lv.getFluidState(p.offset(x, 0, z)).is(FluidTags.LAVA) && lv.getFluidState(p.offset(x, 0, z)).isSource()) n++;
        return n >= 8;
    }

    /** True - yetib keldi. Yo'l topilmasa ham false: nishon {@code goal} o'zgarmaguncha qayta urinadi, uch marta bo'lmasa unutiladi. */
    static boolean travel(Unit u, Bot m, ServerLevel lv, BlockPos to, int near, long now) {
        int r = u.delver.go(u, m, lv, to, near, now);
        if (r == Delver.FAIL) {
            u.wander.bad.add(to.asLong());
            u.wander.bad.add(to.below().asLong());
            u.run.goal = null;
            u.run.frame = null;
        }
        return r == Delver.DONE;
    }

    /** Obsidian ramkaning katagi (burchaklarsiz): x bo'ylab 4, balandligi 5. */
    private static List<BlockPos> ring(BlockPos b) {
        List<BlockPos> out = new ArrayList<>();
        out.add(b.offset(1, 0, 0));
        out.add(b.offset(2, 0, 0));
        for (int y = 1; y <= 3; y++) {
            out.add(b.offset(0, y, 0));
            out.add(b.offset(3, y, 0));
        }
        out.add(b.offset(1, 4, 0));
        out.add(b.offset(2, 4, 0));
        return out;
    }

    static boolean water(ServerLevel lv, BlockPos p) {
        return lv.getFluidState(p).isSource() && lv.getFluidState(p).is(FluidTags.WATER);
    }

    /** Suv chelagi yo'q bo'lsa, ko'rgan suvidan to'ldirib oladi. True - hali yo'lda. */
    private static boolean fetchWater(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (count(m, Items.WATER_BUCKET) > 0) return false;
        if (count(m, Items.BUCKET) == 0) { // hammasida lava: bittasini bo'shatadi
            pourOut(m, lv);
            return true;
        }
        stage(u, s, "Suv olmoqda", now);
        if (s.goal == null || !lv.hasChunkAt(s.goal) || !water(lv, s.goal)) {
            s.goal = null;
            if (now % 10 == 0) s.goal = spot(u, m, lv, st -> st.is(Blocks.WATER), p -> water(lv, p) && !u.wander.bad.contains(p.asLong()));
            if (s.goal == null) {
                Survivor.explore(u, u.wander, m, lv, now);
                return true;
            }
        }
        if (!Delver.reach(m, s.goal)) {
            if (travel(u, m, lv, s.goal, 2, now) && !Delver.reach(m, s.goal)) {
                u.wander.bad.add(s.goal.asLong());
                s.goal = null;
            }
            return true;
        }
        scoop(m, lv, s.goal, Items.WATER_BUCKET);
        s.goal = null;
        return true;
    }

    static void scoop(Bot m, ServerLevel lv, BlockPos p, Item full) {
        m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        Survivor.removeItem(m, Items.BUCKET, 1);
        Survivor.give(m, lv, new ItemStack(full));
        m.swing(InteractionHand.MAIN_HAND);
    }

    private static void pourOut(Bot m, ServerLevel lv) {
        Survivor.removeItem(m, Items.LAVA_BUCKET, 1);
        Survivor.give(m, lv, new ItemStack(Items.BUCKET));
    }

    /** Hozir ko'rinib turgan yoki ilgari ko'rilgan eng yaqin mos blok. */
    static BlockPos spot(Unit u, Bot m, ServerLevel lv, java.util.function.Predicate<BlockState> want, java.util.function.Predicate<BlockPos> ok) {
        BlockPos p = u.sight.find(lv, m, 48, want, q -> ok.test(q) ? 0 : Double.POSITIVE_INFINITY);
        return p != null ? p : u.sight.recall(lv, m.blockPosition(), want, q -> !lv.hasChunkAt(q) || ok.test(q), 160);
    }

    /**
     * Portalni olmos cho'kichsiz quyadi: lava ko'li yonida ramkaning har katagiga, yoniga suv qo'yib turib, chelakdan lava quyadi -
     * lava o'sha zahoti obsidianga aylanadi. Sumkada tayyor obsidian bo'lsa, uni ishlatadi. Oxirida chaqmoqtosh bilan yoqadi.
     */
    static void portal(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.portal != null && lv.getBlockState(s.portal).is(Blocks.NETHER_PORTAL)) {
            enter(u, m, lv, s, now);
            return;
        }
        if (s.wet != null) { // qolipdagi suv: lava qotgach qaytarib oladi
            if (now < s.waitUntil) return;
            if (water(lv, s.wet) && count(m, Items.BUCKET) > 0) scoop(m, lv, s.wet, Items.WATER_BUCKET);
            s.wet = null;
            s.waitUntil = now + 4;
            return;
        }
        boolean ready = count(m, Items.OBSIDIAN) >= 10;
        if (!ready && s.built == 0 && fetchWater(u, m, lv, s, now)) return;
        // toshsiz g'orda na ko'prik, na boshpana quriladi: kamaysa, yonidagi devordan oladi
        if (!ready && s.frame == null && Survivor.buried(lv, m) && quarry(u, m, lv, s, now, 20, 64, "Tosh g'amlamoqda")) return;
        if (!ready && s.lake == null) {
            stage(u, s, "Lava qidirmoqda", now);
            if (now % 10 == 0) s.lake = spot(u, m, lv, st -> st.is(Blocks.LAVA), p -> pool(lv, p) && !u.wander.bad.contains(p.asLong()) && lake(lv, p));
            if (s.lake == null) {
                if (!Quartermaster.glean(u, m, lv, now)) u.scout.prospect(u, m, lv, -50, now); // katta lava ko'llari dunyo tubidagi g'orlarda
                return;
            }
            u.scout.reset();
        }
        if (s.frame == null) {
            if (!ready && Math.sqrt(s.lake.distSqr(m.blockPosition())) > 7) {
                stage(u, s, "Lavaga bormoqda", now);
                if (u.delver.go(u, m, lv, s.lake.above(), 5, now) == Delver.FAIL || lv.hasChunkAt(s.lake) && !pool(lv, s.lake)) {
                    u.wander.bad.add(s.lake.asLong());
                    s.lake = null;
                }
                return;
            }
            if (!m.onGround()) return;
            s.frame = site(m, lv, ready ? null : s.lake);
            s.built = 1;
            if (s.frame == null) {
                s.built = 0;
                if (!ready) u.wander.bad.add(s.lake.asLong());
                s.lake = null;
                return;
            }
        }
        stage(u, s, "Portal qurmoqda", now);
        BlockPos b = s.frame, stand = b.offset(1, 0, -2), f = Delver.feet(m);
        BlockPos cell = null;
        for (BlockPos p : ring(b)) {
            if (lv.getBlockState(p).is(Blocks.OBSIDIAN)) continue;
            cell = p;
            break;
        }
        if (cell != null && count(m, Items.OBSIDIAN) == 0 && count(m, Items.LAVA_BUCKET) == 0) {
            lava(u, m, lv, s, now);
            return;
        }
        if (f.distManhattan(stand) > 1) {
            int r = u.delver.go(u, m, lv, stand, 0, now);
            if (r == Delver.FAIL) s.frame = null;
            return;
        }
        if (Math.hypot(stand.getX() + 0.5 - m.getX(), stand.getZ() + 0.5 - m.getZ()) > 0.4) {
            m.getMoveControl().setWantedPosition(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.5);
            return;
        }
        m.getMoveControl().halt();
        if (clearing(u, m, lv, s, b, f, now) || now % 4 != 0) return;
        if (cell == null) {
            light(m, lv, s, b, now);
            return;
        }
        for (int x = 0; x <= 3; x += 3) for (int y = 0; y <= 4; y += 4) { // burchaklarga oddiy tosh: lava suyanadigan joy
            BlockPos c = b.offset(x, y, 0);
            if ((y == 0 || cell.getY() == b.getY() + 4) && lv.getBlockState(c).canBeReplaced() && Delver.put(m, lv, c)) return;
        }
        m.getLookControl().setLookAt(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5);
        if (count(m, Items.OBSIDIAN) > 0) {
            lv.setBlock(cell, Blocks.OBSIDIAN.defaultBlockState(), 3);
            Survivor.removeItem(m, Items.OBSIDIAN, 1);
            m.swing(InteractionHand.MAIN_HAND);
            return;
        }
        BlockPos w = null;
        for (Direction d : new Direction[] {Direction.UP, cell.getX() == b.getX() ? Direction.EAST : Direction.WEST, Direction.NORTH}) {
            if (cell.getY() == b.getY() + 4 && d != Direction.NORTH) continue; // tepa qatorda: old tomondan
            if (lv.getBlockState(cell.relative(d)).canBeReplaced()) {
                w = cell.relative(d);
                break;
            }
        }
        if (w == null || count(m, Items.WATER_BUCKET) == 0) {
            s.frame = null;
            s.built = 0;
            return;
        }
        // chelakdagi suv, keyin lava: ikkalasi ham qo'l yetadigan joyda
        lv.setBlock(w, Blocks.WATER.defaultBlockState(), 3);
        Survivor.removeItem(m, Items.WATER_BUCKET, 1);
        Survivor.give(m, lv, new ItemStack(Items.BUCKET));
        lv.setBlock(cell, Blocks.LAVA.defaultBlockState(), 3);
        pourOut(m, lv);
        lv.playSound(null, cell, net.minecraft.sounds.SoundEvents.BUCKET_EMPTY_LAVA, net.minecraft.sounds.SoundSource.BLOCKS, 1, 1);
        m.swing(InteractionHand.MAIN_HAND);
        s.wet = w;
        s.waitUntil = now + 6;
    }

    /** Portal o'rnini kovlab bo'shatadi. True - hali ishlamoqda. */
    private static boolean clearing(Unit u, Bot m, ServerLevel lv, State s, BlockPos b, BlockPos f, long now) {
        for (int x = 0; x <= 3; x++) {
            for (int y = 4; y >= 0; y--) {
                for (int z = -1; z <= 0; z++) {
                    BlockPos p = b.offset(x, y, z);
                    BlockState st = lv.getBlockState(p);
                    if (st.is(Blocks.OBSIDIAN) || st.isAir() || st.is(Blocks.NETHER_PORTAL) || st.is(Blocks.FIRE) || (x == 0 || x == 3) && (z == -1 || y == 0 || y == 4)) continue;
                    if (st.getFluidState().is(FluidTags.WATER) && !st.getFluidState().isSource()) return true; // suv oqib ketsin
                    if (st.canBeReplaced() && st.getFluidState().isEmpty()) {
                        lv.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                        continue;
                    }
                    if (!st.getFluidState().isEmpty()) {
                        Delver.put(m, lv, p);
                        return true;
                    }
                    int r = Survivor.mine(u, u.wander, m, lv, p, now, Delver.reach(m, p));
                    if (r == Survivor.FAIL || r == Survivor.NEAR) {
                        s.frame = null;
                        s.built = 0;
                        if (s.lake != null) u.wander.bad.add(s.lake.asLong());
                        s.lake = null;
                    }
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Portal uchun joy: ramkaning pastki chap burchagi, bot uning ro'parasida turadi. Lavaga yaqin, lekin tegmaydi; kovlanadigan
     * bloki kam bo'lgani yaxshi. Topilmasa null.
     */
    private static BlockPos site(Bot m, ServerLevel lv, BlockPos lake) {
        BlockPos f = Delver.feet(m), best = null;
        double low = Double.MAX_VALUE;
        for (BlockPos c : BlockPos.betweenClosed(f.offset(-8, -2, -8), f.offset(8, 3, 8))) {
            if (!Worker.standable(lv, c) || !lv.getFluidState(c).isEmpty()) continue;
            BlockPos b = c.offset(-1, 0, 2);
            double cost = Math.sqrt(c.distSqr(f)) + (lake == null ? 0 : Math.sqrt(c.distSqr(lake)));
            for (int x = -1; x <= 4 && cost < low; x++) {
                for (int y = -1; y <= 5 && cost < low; y++) {
                    for (int z = -2; z <= 1; z++) {
                        BlockPos p = b.offset(x, y, z);
                        BlockState st = lv.getBlockState(p);
                        if (!st.getFluidState().isEmpty() || st.hasBlockEntity() || st.getDestroySpeed(lv, p) < 0) cost += 1000;
                        if (y == -1 && z == 0 && x >= 0 && x <= 3 && Delver.open(lv, p)) cost += 1.5;
                        if (y >= 0 && y <= 4 && x >= 0 && x <= 3 && (z == 0 || z == -1) && !Delver.open(lv, p)) cost += 1.2;
                    }
                }
            }
            if (cost >= low || cost >= 1000) continue;
            low = cost;
            best = b;
        }
        return best;
    }

    /** Bo'sh chelaklarga lava oladi (bittasi suv uchun qoladi). */
    private static void lava(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.cell == null || !lv.getFluidState(s.cell).is(FluidTags.LAVA) || !lv.getFluidState(s.cell).isSource()) {
            s.cell = null;
            if (now % 5 == 0) s.cell = u.sight.find(lv, m, 32, st -> st.is(Blocks.LAVA), p -> pool(lv, p) && !u.wander.bad.contains(p.asLong()) ? 0 : Double.POSITIVE_INFINITY);
            if (s.cell == null && now % 100 == 99) { // tugab qoldi: boshqa ko'l
                s.lake = null;
                s.frame = null;
                s.built = 0;
            }
            if (s.cell == null) {
                if (s.lake != null && s.lake.distManhattan(m.blockPosition()) > 4) u.delver.go(u, m, lv, s.lake.above(), 3, now);
                return;
            }
        }
        if (Delver.reach(m, s.cell)) {
            scoop(m, lv, s.cell, Items.LAVA_BUCKET);
            s.cell = null;
            s.waitUntil = now + 4;
            return;
        }
        int r = u.delver.go(u, m, lv, s.cell.above(), 2, now);
        if (r == Delver.FAIL || r == Delver.DONE && !Delver.reach(m, s.cell)) {
            u.wander.bad.add(s.cell.asLong());
            s.cell = null;
        }
    }

    private static void light(Bot m, ServerLevel lv, State s, BlockPos b, long now) {
        int flint = m.slotOf(Items.FLINT_AND_STEEL);
        if (flint < 0) {
            s.frame = null;
            return;
        }
        m.getInventory().setSelectedSlot(flint);
        BlockPos base = b.offset(1, 0, 0);
        m.gameMode.useItemOn(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(base).add(0, 0.5, 0), Direction.UP, base, false));
        m.swing(InteractionHand.MAIN_HAND);
        if (lv.getBlockState(base.above()).is(Blocks.NETHER_PORTAL)) {
            s.portal = base.above();
        } else if (++s.tries > 12) {
            s.tries = 0;
            s.frame = null;
            s.built = 0;
        }
        s.waitUntil = now + 10;
    }

    /** Yongan portalga borib ichida kutadi. */
    private static void enter(Unit u, Bot m, ServerLevel lv, State s, long now) {
        BlockPos p = s.portal;
        if (lv.getBlockState(Delver.feet(m)).is(Blocks.NETHER_PORTAL)) {
            m.getNavigation().stop();
            u.delver.reset();
            if (m.isOnPortalCooldown()) { // hozirgina shu portaldan chiqqan: bir chetga chiqmasa, portal qayta ishlamaydi
                BlockPos f = Delver.feet(m);
                boolean x = lv.getBlockState(f).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS) == Direction.Axis.X;
                int side = Delver.open(lv, x ? f.offset(0, 0, 1) : f.offset(1, 0, 0)) ? 1 : -1;
                m.sure = true;
                m.getMoveControl().setWantedPosition(f.getX() + 0.5 + (x ? 0 : side * 1.4), m.getY(), f.getZ() + 0.5 + (x ? side * 1.4 : 0), 0.7);
                s.waitUntil = now; // keyingi tickda davom etadi
                return;
            }
            m.getMoveControl().halt();
            s.enteredAt = now;
            return; // o'yin 4 soniyadan keyin o'tkazadi
        }
        if (lv.hasChunkAt(p) && !lv.getBlockState(p).is(Blocks.NETHER_PORTAL)) {
            BlockPos again = Survivor.scan(lv, p, 1, st -> st.is(Blocks.NETHER_PORTAL), x -> true);
            s.portal = again;
            if (again == null) s.built = 0;
            return;
        }
        if (!lv.hasChunkAt(p)) {
            u.delver.go(u, m, lv, p, 2, now);
            return;
        }
        while (lv.getBlockState(p.below()).is(Blocks.NETHER_PORTAL)) p = p.below();
        // ramka chetiga urilib qolmasligi uchun portalning ro'parasidan kiradi
        boolean alongX = lv.getBlockState(p).getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS) == Direction.Axis.X;
        double side = alongX ? m.getZ() - p.getZ() - 0.5 : m.getX() - p.getX() - 0.5;
        BlockPos door = alongX ? p.offset(0, 0, side < 0 ? -1 : 1) : p.offset(side < 0 ? -1 : 1, 0, 0);
        double off = alongX ? m.getX() - p.getX() - 0.5 : m.getZ() - p.getZ() - 0.5;
        if (!m.isOnPortalCooldown() && Math.abs(off) < 0.45 && Math.abs(side) < 1.7 && Math.abs(m.getY() - p.getY()) < 1.3) {
            m.sure = true;
            m.getMoveControl().setWantedPosition(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0.8);
            return;
        }
        if (m.isOnPortalCooldown() && Math.abs(side) < 2.5) return; // portal tinchlansin
        if (u.delver.go(u, m, lv, door, 0, now) == Delver.DONE) m.getMoveControl().setWantedPosition(door.getX() + 0.5, door.getY(), door.getZ() + 0.5, 0.5);
    }

    // ---- joylarni topish ----

    /**
     * Netherni bo'lakma-bo'lak ko'rib chiqadi: eng yaqin ko'rilmagan bo'lakning markaziga boradi, yo'lda ko'zi atrofda. Bastion
     * ko'rinsa, bu bo'lakda qal'a yo'q - keyingisiga o'tadi.
     */
    private static void sweep(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (now % 40 == 0) {
            BlockPos fort = u.sight.recall(lv, m.blockPosition(), BASTION, p -> !s.swept.contains(region(p)), 150);
            if (fort != null) {
                s.swept.add(region(fort));
                if (s.sweep != null && region(s.sweep) == region(fort)) s.sweep = null;
            }
        }
        BlockPos known = Atlas.get() == null || s.mapped && s.sweep != null ? null : Atlas.get().fortress(m.blockPosition(), p -> !s.swept.contains(region(p)));
        if (known != null) { // sid topilgan: qal'a qayerdaligi ma'lum
            s.sweep = known.atY(TRAVEL_Y);
            s.mapped = true;
            u.delver.reset();
        }
        if (s.sweep == null) {
            s.mapped = false;
            int rx = Math.floorDiv(m.getBlockX(), REGION), rz = Math.floorDiv(m.getBlockZ(), REGION);
            double low = Double.MAX_VALUE;
            for (int x = rx - 3; x <= rx + 3; x++) {
                for (int z = rz - 3; z <= rz + 3; z++) {
                    BlockPos c = new BlockPos(x * REGION + REGION * 23 / 54, TRAVEL_Y, z * REGION + REGION * 23 / 54);
                    double d = Math.hypot(c.getX() - m.getX(), c.getZ() - m.getZ());
                    if (s.swept.contains(region(c)) || d >= low) continue;
                    low = d;
                    s.sweep = c;
                }
            }
            if (s.sweep == null) {
                s.swept.clear();
                return;
            }
        }
        int r = u.delver.go(u, m, lv, s.sweep, 12, now);
        if (r == Delver.WORKING) return;
        s.swept.add(region(s.sweep));
        s.sweep = null;
        s.mapped = false;
    }

    private static long region(BlockPos p) {
        return (long) Math.floorDiv(p.getX(), REGION) << 32 ^ Math.floorDiv(p.getZ(), REGION) & 0xffffffffL;
    }

    private static final java.util.function.Predicate<BlockState> BASTION = st -> st.is(Blocks.POLISHED_BLACKSTONE_BRICKS) || st.is(Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS) || st.is(Blocks.GILDED_BLACKSTONE);
    private static final java.util.function.Predicate<BlockState> FORTRESS = st -> st.is(Blocks.NETHER_BRICKS) || st.is(Blocks.NETHER_BRICK_FENCE) || st.is(Blocks.NETHER_BRICK_STAIRS);
    static final java.util.function.Predicate<BlockState> STRONGHOLD = st -> st.is(Blocks.STONE_BRICKS) || st.is(Blocks.MOSSY_STONE_BRICKS) || st.is(Blocks.CRACKED_STONE_BRICKS) || st.is(Blocks.INFESTED_STONE_BRICKS);
    private static final java.util.function.Predicate<BlockState> FOREST = st -> st.is(Blocks.WARPED_NYLIUM) || st.is(Blocks.WARPED_WART_BLOCK) || st.is(Blocks.WARPED_STEM);

    // ---- Nether ----

    private static void nether(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (s.netherSide == null || s.enteredAt > 0 && now - s.enteredAt < 40) {
            s.netherSide = Delver.feet(m);
            if (s.portal != null) s.overPortal = s.portal;
            s.portal = null;
            s.enteredAt = 0;
            s.built = 0;
            s.frame = null;
            s.goal = null;
        }
        boolean bare = !Skills.owns(m, "stone_pickaxe") || !Skills.owns(m, "stone_sword");
        if (Care.pantry(m) < 5 && m.getFoodData().getFoodLevel() < 17 && !readyForEnd(m, s)) s.hungry = true;
        if (mend(u, m, lv, now)) return;
        bare = !Skills.owns(m, "stone_pickaxe") || !Skills.owns(m, "stone_sword");
        if (bare || s.hungry) { // narsasi yo'qolgan yoki ovqati tugagan: qaytib, qaytadan jihozlanadi
            stage(u, s, bare ? "Oddiy olamga qaytib jihozlanadi" : "Ovqat uchun oddiy olamga qaytmoqda", now);
            if (s.portal == null || lv.hasChunkAt(s.portal) && !lv.getBlockState(s.portal).is(Blocks.NETHER_PORTAL)) {
                s.portal = Survivor.scan(lv, s.netherSide, 1, st -> st.is(Blocks.NETHER_PORTAL), p -> true);
            }
            if (s.portal != null) enter(u, m, lv, s, now);
            else u.delver.go(u, m, lv, s.netherSide, 3, now);
            return;
        }
        boolean start = s.netherSide.distSqr(m.blockPosition()) < 40 * 40;
        if (quarry(u, m, lv, s, now, start ? 100 : 24, start ? 190 : 120, "Nether: blok yig'moqda")) return; // ko'prik uchun
        if (powder(m) < need(m, s)) {
            blazes(u, m, lv, s, now);
            return;
        }
        if (!readyForEnd(m, s)) {
            pearls(u, m, lv, s, now);
            return;
        }
        home(u, m, lv, s, now);
    }

    /** Boshqa olamda asbobi sinsa, sumkasidagi yog'och va toshdan yangisini yasaydi. True - hozir yasamoqda. */
    static boolean mend(Unit u, Bot m, ServerLevel lv, long now) {
        if (u.trip == null && now % 40 == 0) {
            for (String w : new String[] {"stone_pickaxe", "stone_sword"}) {
                if (Skills.owns(m, w) || u.trip != null) continue;
                Quartermaster.Trip t = Quartermaster.fetch(u, m, lv, w.endsWith("pickaxe") ? Items.STONE_PICKAXE : Items.STONE_SWORD, 1);
                if (t != null && t.fromBag()) u.trip = t;
            }
        }
        if (u.trip == null) return false;
        if (Quartermaster.tick(u, m, lv, u.trip, now) != Quartermaster.Result.WORKING) u.trip = null;
        return true;
    }

    /**
     * Yo'l uchun tosh yig'adi: {@code low} dan kamaysa boshlaydi, {@code high} ga yetganda to'xtaydi. Avval qo'li yetadigan
     * bloklarni oladi; oyog'i ostidagisi va yonida lava borlariga tegmaydi.
     */
    static boolean quarry(Unit u, Bot m, ServerLevel lv, State s, long now, int low, int high, String label) {
        int have = Delver.blocks(m);
        if (have < low && now >= s.quarryAt) s.quarry = true;
        if (have >= high) s.quarry = false;
        if (!s.quarry) return false;
        if (!Skills.owns(m, "wooden_pickaxe")) return s.quarry = false; // cho'kichsiz toshdan hech narsa tushmaydi
        if (s.rock != null && (!brick(lv, s.rock) || u.wander.bad.contains(s.rock.asLong()))) s.rock = null;
        if (s.rock == null || !Delver.reach(m, s.rock)) {
            BlockPos f = Delver.feet(m), best = null;
            double near = Double.MAX_VALUE;
            for (BlockPos p : BlockPos.betweenClosed(f.offset(-4, -1, -4), f.offset(4, 4, 4))) {
                double d = p.distToCenterSqr(m.getEyePosition());
                if (d >= near || !Delver.reach(m, p) || !brick(lv, p) || u.wander.bad.contains(p.asLong()) || Survivor.lavaNear(lv, p) || !Survivor.exposed(lv, p)) continue;
                if (p.getY() < f.getY()) { // yerdan bir qatlam: oyoq osti va tagi bo'sh joy qoladi
                    d += 30;
                    if (d >= near || p.distManhattan(f.below()) < 2 || !brick(lv, p.below())) continue;
                }
                near = d;
                best = p.immutable();
            }
            if (best != null) s.rock = best;
        }
        if (s.rock == null) {
            if (now % 10 != 0) return true;
            s.rock = u.sight.find(lv, m, 32, st -> ROCK.contains(st.getBlock()),
                p -> Math.abs(p.getY() - m.getBlockY()) < 14 && !u.wander.bad.contains(p.asLong()) && !Survivor.lavaNear(lv, p) && brick(lv, p.below()) && (brick(lv, p.above()) || lv.dimension() == Level.END) ? 0 : Double.POSITIVE_INFINITY);
            if (s.rock == null) {
                s.quarry = false; // atrofda tosh yo'q: boricha davom etadi
                s.quarryAt = now + 400;
                return false;
            }
        }
        stage(u, s, label, now);
        if (Delver.reach(m, s.rock)) {
            if (Survivor.mine(u, u.wander, m, lv, s.rock, now, true) == Survivor.FAIL) u.wander.bad.add(s.rock.asLong());
        } else {
            int r = u.delver.go(u, m, lv, s.rock, 2, now);
            if (r == Delver.FAIL || r == Delver.DONE && !Delver.reach(m, s.rock)) u.wander.bad.add(s.rock.asLong());
        }
        return true;
    }

    private static final java.util.Set<net.minecraft.world.level.block.Block> ROCK = java.util.Set.of(Blocks.NETHERRACK, Blocks.BLACKSTONE, Blocks.BASALT, Blocks.SOUL_SOIL, Blocks.SOUL_SAND,
        Blocks.END_STONE, Blocks.STONE, Blocks.DEEPSLATE, Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.TUFF, Blocks.ANDESITE, Blocks.DIORITE, Blocks.GRANITE, Blocks.NETHER_BRICKS, Blocks.DIRT);

    private static boolean brick(ServerLevel lv, BlockPos p) {
        return ROCK.contains(lv.getBlockState(p).getBlock());
    }

    private static void blazes(Unit u, Bot m, ServerLevel lv, State s, long now) {
        if (Care.loot(u, m, lv, now, 7)) return;
        List<Blaze> all = lv.getEntitiesOfClass(Blaze.class, m.getBoundingBox().inflate(48, 24, 48), b -> b.isAlive() && m.hasLineOfSight(b));
        Blaze far = null;
        for (Blaze b : all) if (far == null || b.distanceToSqr(m) < far.distanceToSqr(m)) far = b;
        all.removeIf(b -> b.distanceTo(m) > 16);
        if (!all.isEmpty()) {
            u.care.hunted = net.minecraft.world.entity.EntityType.BLAZE;
            u.care.huntUntil = now + 5;
            if (duel(u, m, lv, s, all, now)) return;
        }
        if (s.throne == null && now % 20 == 0) s.throne = spot(u, m, lv, st -> st.is(Blocks.SPAWNER), p -> !u.wander.bad.contains(p.asLong()));
        if (s.throne != null && lv.hasChunkAt(s.throne) && !lv.getBlockState(s.throne).is(Blocks.SPAWNER)) s.throne = null;
        if (s.throne != null) {
            stage(u, s, "Blaze ovlamoqda", now);
            u.delver.wild = true;
            BlockPos spawner = s.throne;
            int near = Math.max(1, 4 - s.closer);
            int r = u.delver.go(u, m, lv, spawner.above(), near, now);
            if (r == Delver.DONE && near > 1) { // devor ortida tursa, blazelar uni ko'rmaydi ham, kelmaydi ham
                BlockHitResult h = lv.clip(new net.minecraft.world.level.ClipContext(m.getEyePosition(), Vec3.atCenterOf(spawner), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, m));
                if (!h.getBlockPos().equals(spawner)) s.closer++;
            }
            if (r == Delver.FAIL) {
                s.closer = 0;
                u.wander.bad.add(spawner.asLong());
                s.throne = null;
                s.waitUntil = now + 20;
            }
            return;
        }
        if (Atlas.get() != null && now % 20 == 0 && s.lair == null) { // sid topilgan bo'lsa, spawner qayerdaligi ham ma'lum
            BlockPos fort = Atlas.get().fortress(m.blockPosition(), p -> Atlas.get().rooms(p, true).stream().anyMatch(q -> !u.wander.bad.contains(q.asLong())));
            if (fort != null) s.lair = Atlas.get().rooms(fort, true).stream().filter(q -> !u.wander.bad.contains(q.asLong())).min(java.util.Comparator.comparingDouble(q -> q.distSqr(m.blockPosition()))).orElse(null);
        }
        if (s.lair != null && far == null) {
            stage(u, s, "Blaze spawneriga bormoqda", now);
            u.delver.wild = s.lair.distSqr(m.blockPosition()) < 70 * 70;
            if (u.delver.go(u, m, lv, s.lair.above(), 3, now) == Delver.WORKING) return;
            u.wander.bad.add(s.lair.asLong()); // borib bo'lmadi yoki u yerda yo'q ekan
            s.lair = null;
            return;
        }
        if (now % 20 == 0 && (s.fortress == null || u.sight.been(lv, s.fortress))) s.fortress = u.sight.recall(lv, m.blockPosition(), FORTRESS, p -> !u.sight.been(lv, p) && !u.wander.bad.contains(p.asLong()), 400);
        if (s.fortress == null) {
            stage(u, s, "Nether qal'asini qidirmoqda", now);
            u.delver.wild = false;
            sweep(u, m, lv, s, now);
            return;
        }
        u.delver.wild = true;
        if (far != null) { // uzoqda blaze ko'rindi: spawner o'sha yerda
            stage(u, s, "Blaze ovlamoqda", now);
            u.delver.go(u, m, lv, far.blockPosition(), 6, now);
            return;
        }
        stage(u, s, "Qal'a ichini kezmoqda", now);
        // ko'prik va yo'laklarning ko'rilmagan tomoni, keyin ko'rib, hali bormagan devorlari
        if (u.scout.wander(u, m, lv, 48, p -> FORTRESS.test(lv.getBlockState(p.below())) ? Math.sqrt(p.distSqr(m.blockPosition())) + 2 * Math.abs(p.getY() - m.getY()) : Double.POSITIVE_INFINITY, now)) return;
        int r = u.delver.go(u, m, lv, s.fortress, 3, now);
        if (r == Delver.WORKING) return;
        u.sight.visited(lv, s.fortress, 8);
        s.fortress = null;
    }

    /** Blaze qo'li yetadigan joyda bo'lsa uradi, pastda bo'lsa boradi; uchib o'q otsa, spawner yonida qalqon ortida kutadi. */
    private static boolean duel(Unit u, Bot m, ServerLevel lv, State s, List<Blaze> all, long now) {
        if (m.getHealth() <= 8 + 2 * Math.min(3, all.size() - 1) && m.onGround() && Delver.blocks(m) >= 9 && Care.canHeal(m)) { // ko'p bo'lsa, ertaroq chekinadi
            u.care.shelterSince = now;
            return true;
        }
        stage(u, s, "Blaze ovlamoqda", now);
        Vec3 eye = m.getEyePosition();
        Blaze near = null, low = null;
        for (Blaze b : all) {
            if (near == null || b.distanceToSqr(m) < near.distanceToSqr(m)) near = b;
            double dy = b.getY() - m.getY(), h = Math.hypot(b.getX() - m.getX(), b.getZ() - m.getZ());
            if (dy > 1.9 || dy < -3 || h > 10) continue;
            boolean floor = false; // ostida pol bor: jar ustiga quvib bormaydi
            for (int i = 0; i <= 3 && !floor; i++) floor = !Delver.open(lv, BlockPos.containing(b.getX(), b.getY() - 0.1 - i, b.getZ()));
            if (floor && (low == null || b.distanceToSqr(m) < low.distanceToSqr(m))) low = b;
        }
        Care.pad(m, lv, now);
        if (strike(m, near)) return true;
        if (low != null) {
            u.delver.pause();
            m.setTarget(low);
            u.care.prey = low;
            return true;
        }
        if (s.throne == null || near.distanceTo(m) > 12) return false; // hali yo'lda: to'xtamay boraveradi
        if (Math.hypot(s.throne.getX() + 0.5 - m.getX(), s.throne.getZ() + 0.5 - m.getZ()) > 3.5) return false;
        block(m, lv, near);
        return true;
    }

    /** Qo'li yetsa uradi (qalqonni tushirib). */
    static boolean strike(Bot m, LivingEntity e) {
        if (e.getBoundingBox().distanceToSqr(m.getEyePosition()) > 2.9 * 2.9) return false;
        double h = 0;
        for (double k : new double[] {0.6, 0.3, 0.9}) { // ko'rinib turgan joyi
            if (h > 0) break;
            Vec3 p = new Vec3(e.getX(), e.getY() + e.getBbHeight() * k, e.getZ());
            if (m.level().clip(new net.minecraft.world.level.ClipContext(m.getEyePosition(), p, net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, m)).getType()
                != net.minecraft.world.phys.HitResult.Type.BLOCK) h = p.y;
        }
        if (h == 0) return false;
        m.getMoveControl().halt();
        m.getLookControl().setLookAt(e.getX(), h, e.getZ());
        if (m.getAttackStrengthScale(0.5f) < 0.95f) return true;
        if (m.isUsingItem()) m.stopUsingItem();
        m.getInventory().setSelectedSlot(0);
        m.attack(e);
        m.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    static void block(Bot m, ServerLevel lv, LivingEntity from) {
        m.getMoveControl().halt();
        m.getNavigation().stop();
        m.getLookControl().setLookAt(from.getX(), from.getY() + from.getBbHeight() * 0.5, from.getZ());
        if (!m.getOffhandItem().is(Items.SHIELD) || m.getCooldowns().isOnCooldown(m.getOffhandItem())) return;
        m.guarding = true;
        if (!m.isUsingItem()) m.gameMode.useItem(m, lv, m.getOffhandItem(), InteractionHand.OFF_HAND);
    }

    /**
     * Endermen (bo'yi 2.9 blok) ikki blok balandlikdagi tom ostiga kira olmaydi, bot esa tom chetidan uraveradi. Tom qo'yib, ko'ziga
     * qaraydi - enderman o'zi keladi. False - bu enderman kelmadi.
     */
    private static boolean trap(Unit u, Bot m, ServerLevel lv, EnderMan man, State s, long now) {
        if (m.getHealth() <= 8 && m.onGround() && Care.canHeal(m)) {
            u.care.shelterSince = now;
            return true;
        }
        if (s.trapId != man.getId()) {
            s.trapId = man.getId();
            s.trapSince = now;
        }
        long in = now - s.trapSince;
        boolean angry = man.getTarget() == m;
        double dy = Math.abs(man.getY() - m.getY());
        if (in > (angry ? 110 : 60) && man.distanceTo(m) > 3.5) { // kelmayapti: o'zi boradi
            if (in > 420 || !angry && in > 160) {
                s.skip.add(man.getId());
                s.trapId = -1;
                return false;
            }
            if (dy > 3 || man.distanceTo(m) > 9 || !m.hasLineOfSight(man)) return u.delver.go(u, m, lv, man.blockPosition(), 2, now) != Delver.FAIL;
            u.delver.pause();
            m.setTarget(man);
            u.care.prey = man;
            return true;
        }
        u.delver.pause();
        BlockPos f = Delver.feet(m);
        Care.pad(m, lv, now);
        for (EnderMan e : lv.getEntitiesOfClass(EnderMan.class, m.getBoundingBox().inflate(4), x -> x.isAlive() && x.getTarget() == m)) if (strike(m, e)) return true;
        double cx = f.getX() + 0.5, cz = f.getZ() + 0.5;
        if (Math.hypot(cx - m.getX(), cz - m.getZ()) > 0.15) m.getMoveControl().setWantedPosition(cx, m.getY(), cz, 0.35);
        else m.getMoveControl().halt();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                BlockPos p = f.offset(x, 2, z);
                if (Delver.open(lv, p) && now % 2 == 0 && Delver.put(m, lv, p)) return true;
            }
        }
        // ko'ziga qarab turilsa, jahli chiqqan enderman qotib qoladi: keyin yerga qaraladi
        if (man.getTarget() == m) m.getLookControl().setLookAt(m.getX() + 0.5, m.getY(), m.getZ());
        else {
            m.stare = true;
            m.getLookControl().setLookAt(man.getX(), man.getEyeY(), man.getZ());
        }
        return true;
    }

    private static void pearls(Unit u, Bot m, ServerLevel lv, State s, long now) {
        u.delver.wild = false;
        if (Care.loot(u, m, lv, now, 8)) return;
        EnderMan man = null;
        u.care.hunted = net.minecraft.world.entity.EntityType.ENDERMAN;
        u.care.huntUntil = now + 5;
        for (EnderMan e : lv.getEntitiesOfClass(EnderMan.class, m.getBoundingBox().inflate(14, 6, 14), x -> x.isAlive() && x.getTarget() == m)) {
            if (man == null || e.distanceToSqr(m) < man.distanceToSqr(m)) man = e;
        }
        if (man != null && m.onGround() && Delver.blocks(m) >= 12) { // jahli chiqqan: tom ostida kutib olinadi
            stage(u, s, "Endermen ovlamoqda", now);
            if (trap(u, m, lv, man, s, now)) return;
        }
        man = null;
        for (EnderMan e : lv.getEntitiesOfClass(EnderMan.class, m.getBoundingBox().inflate(64, 24, 64), x -> x.isAlive() && !s.skip.contains(x.getId()) && Sight.notices(m, x, 64))) {
            if (man == null || e.distanceToSqr(m) < man.distanceToSqr(m)) man = e;
        }
        if (man != null) {
            stage(u, s, "Endermen ovlamoqda", now);
            if (man.distanceTo(m) < 14 && Math.abs(man.getY() - m.getY()) < 3.5 && m.hasLineOfSight(man) && m.onGround() && Delver.blocks(m) >= 12 && trap(u, m, lv, man, s, now)) return;
            if (u.delver.go(u, m, lv, man.blockPosition(), 3, now) != Delver.FAIL) return;
            s.skip.add(man.getId());
        }
        if (man == null && now % 1200 == 0) s.skip.clear();
        if (now % 20 == 0 && (s.forest == null || u.sight.been(lv, s.forest))) s.forest = u.sight.recall(lv, m.blockPosition(), FOREST, p -> !u.sight.been(lv, p), 500);
        if (s.forest == null) {
            stage(u, s, "Endermen va warped o'rmonni qidirmoqda", now);
            if (now % 6000 == 0) s.swept.clear();
            sweep(u, m, lv, s, now);
            return;
        }
        stage(u, s, "Warped o'rmonni kezmoqda", now);
        if (u.delver.go(u, m, lv, s.forest, 6, now) == Delver.WORKING) return;
        u.sight.visited(lv, s.forest, 12);
        s.forest = null;
    }

    /** Kelgan portalidan oddiy olamga qaytadi. */
    private static void home(Unit u, Bot m, ServerLevel lv, State s, long now) {
        u.delver.wild = false;
        if (quarry(u, m, lv, s, now, 200, 330, "End uchun blok yig'moqda")) return;
        stage(u, s, "Portaldan qaytmoqda", now);
        if (s.portal == null || lv.hasChunkAt(s.portal) && !lv.getBlockState(s.portal).is(Blocks.NETHER_PORTAL)) {
            s.portal = Survivor.scan(lv, s.netherSide, 1, st -> st.is(Blocks.NETHER_PORTAL), p -> true); // kirganda ko'rgan portali
        }
        if (s.portal != null) enter(u, m, lv, s, now);
        else if (u.delver.go(u, m, lv, s.netherSide, 3, now) == Delver.DONE) portal(u, m, lv, s, now);
    }
}
