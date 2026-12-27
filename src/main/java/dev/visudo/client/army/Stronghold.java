package dev.visudo.client.army;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EndPortalFrameBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Speedrunning stronghold bosqichi: ender ko'zi yoki hisoblangan sid bo'yicha topadi, portal xonasiga yo'l ochadi
 * (kerak bo'lsa suv ostidan) va ko'zlarni ramkaga qo'yadi. Xotirasi {@link Runner.State} da.
 */
final class Stronghold {
    private Stronghold() {
    }

    static void craftEyes(Bot m, ServerLevel lv) {
        while (Runner.count(m, Items.ENDER_PEARL) > 0 && Runner.powder(m) > 0 && Runner.eyes(m) < Runner.EYES) {
            if (Runner.count(m, Items.BLAZE_POWDER) == 0) {
                Survivor.removeItem(m, Items.BLAZE_ROD, 1);
                Survivor.give(m, lv, new ItemStack(Items.BLAZE_POWDER, 2));
            }
            Survivor.removeItem(m, Items.BLAZE_POWDER, 1);
            Survivor.removeItem(m, Items.ENDER_PEARL, 1);
            Survivor.give(m, lv, new ItemStack(Items.ENDER_EYE));
        }
    }

    /** Uchayotgan ko'zni kuzatadi. True - hali kuzatmoqda (yoki tushgan ko'zni qaytarib olmoqda). */
    private static boolean watch(Unit u, Bot m, ServerLevel lv, Runner.State s, long now) {
        if (s.eye != null) {
            m.getNavigation().stop();
            m.getMoveControl().halt();
            if (!s.eye.isRemoved()) {
                s.last = s.eye.position();
                m.getLookControl().setLookAt(s.last.x, s.last.y, s.last.z);
                return true;
            }
            double dx = s.last.x - s.from.x, dz = s.last.z - s.from.z, h = Math.hypot(dx, dz);
            if (s.last.y < s.from.y - 1 || h < 6) { // pastga sho'ng'idi: stronghold shu yerning ostida
                s.stronghold = BlockPos.containing(s.last.x, 30, s.last.z);
                s.inside = true;
            } else {
                s.throwsAt.add(new double[] {s.from.x, s.from.z, dx / h, dz / h});
                aim(m, s);
            }
            s.eye = null;
            s.eyeUntil = now + 100;
            return true;
        }
        return now < s.eyeUntil && Care.loot(u, m, lv, now, 20);
    }

    /** Otilgan ko'zlar chizig'idan strongholdni topadi: ikki chiziq kesishgan joy; bittasi bo'lsa, keyingi otish joyini tanlaydi. */
    private static void aim(Bot m, Runner.State s) {
        double[] b = s.throwsAt.getLast();
        s.stronghold = null;
        for (double[] a : s.throwsAt) {
            double cross = a[2] * b[3] - a[3] * b[2];
            if (a == b || Math.abs(cross) < 0.01) continue;
            double t = ((b[0] - a[0]) * b[3] - (b[1] - a[1]) * b[2]) / cross;
            double x = a[0] + a[2] * t, z = a[1] + a[3] * t;
            if (t > 0 && (x - b[0]) * b[2] + (z - b[1]) * b[3] > 0) s.stronghold = BlockPos.containing(x, 64, z);
        }
        // chiziqdan yonga burilib yuradi: ikkinchi otishda burchak farqi katta bo'lsin
        double c = Math.cos(0.4), n = Math.sin(0.4), step = 170;
        s.next = s.stronghold != null ? s.stronghold : BlockPos.containing(b[0] + (b[2] * c - b[3] * n) * step, 64, b[1] + (b[2] * n + b[3] * c) * step);
    }

    /**
     * Ko'l yoki dengiz ostidagi joy: yaqinda quruqlik bo'lsa, o'sha yerdan kovlab boradi ({@code s.shore}), bo'lmasa suv tubidan
     * muhrlab tushadi. True - hozir sho'ng'imoqda.
     */
    private static boolean dive(Unit u, Bot m, ServerLevel lv, Runner.State s, BlockPos to, long now) {
        if (s.sink.on) {
            Runner.stage(u, s, "Suv tubidan kovlab tushmoqda", now);
            if (s.sink.tick(u, m, lv, now)) return true;
            u.delver.reset();
            s.sinkAt = now + 60;
            return false;
        }
        if (!m.isInWater() || m.getY() <= to.getY() + 8 || now < s.sinkAt || s.shore != null && !s.landed) return false;
        s.sinkAt = now + 40;
        if (s.shore == null) s.shore = shore(lv, to, m);
        if (s.shore == null || s.landed) s.sink.start(m, false);
        return s.sink.on;
    }

    /** {@code to} ga eng yaqin quruq yer (yuklangan joylardan). */
    private static BlockPos shore(ServerLevel lv, BlockPos to, Bot m) {
        BlockPos best = null;
        double low = Double.MAX_VALUE;
        for (int x = -128; x <= 128; x += 4) {
            for (int z = -128; z <= 128; z += 4) {
                BlockPos p = to.offset(x, 0, z);
                double d = Math.hypot(x, z) + 0.4 * Math.hypot(p.getX() - m.getX(), p.getZ() - m.getZ());
                if (d >= low || !dry(lv, p) || !dry(lv, p.offset(3, 0, 0)) || !dry(lv, p.offset(-3, 0, 0)) || !dry(lv, p.offset(0, 0, 3)) || !dry(lv, p.offset(0, 0, -3))) continue;
                low = d;
                best = p.atY(lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()));
            }
        }
        return best;
    }

    private static boolean dry(ServerLevel lv, BlockPos p) {
        if (!lv.hasChunkAt(p)) return false;
        BlockPos top = p.atY(lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p.getX(), p.getZ()) - 1);
        return lv.getFluidState(top).isEmpty() && lv.getFluidState(top.above()).isEmpty();
    }

    private static void toss(Bot m, ServerLevel lv, Runner.State s, long now) {
        int i = m.slotOf(Items.ENDER_EYE);
        if (i < 0) return;
        m.getInventory().setSelectedSlot(i);
        m.setXRot(-30);
        m.gameMode.useItem(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND);
        m.swing(InteractionHand.MAIN_HAND);
        for (var e : lv.getEntitiesOfClass(net.minecraft.world.entity.projectile.EyeOfEnder.class, m.getBoundingBox().inflate(3))) if (e.tickCount <= 1) s.eye = e;
        s.from = s.eye == null ? null : new Vec3(m.getX(), s.eye.getY(), m.getZ());
        s.last = s.from;
        s.waitUntil = now + (s.eye == null ? 100 : 0);
    }

    /** Yer ustida uzoqqa yurish: oddiy yo'l tezroq, tiqilib qolsa kovlab o'tadi. True - yetdi. */
    private static boolean march(Unit u, Bot m, ServerLevel lv, Runner.State s, BlockPos to, int near, long now) {
        double d = Math.hypot(m.getX() - to.getX() - 0.5, m.getZ() - to.getZ() - 0.5);
        if (d <= near) return true;
        if (!Survivor.buried(lv, m) && now >= s.nudgeUntil) {
            Pilot.navTo(u, m, lv, to.getX() + 0.5, 64, to.getZ() + 0.5, now);
            if (!u.stuck.check(now, m.getX(), m.getZ()) || ++u.stuckEvents % 3 != 0) return false;
            s.nudgeUntil = now + 200;
        }
        BlockPos g = to.atY((int) Pilot.surfaceY(lv, to.getX(), to.getZ(), Math.max(66, Pilot.surfaceY(lv, m.getX(), m.getZ(), 66))));
        return u.delver.go(u, m, lv, g, near, now) == Delver.DONE;
    }

    /** Ender ko'zi bilan strongholdni topadi, ustidan kovlab tushadi va xonama-xona kezib Runner.portal xonasini izlaydi. */
    static void stronghold(Unit u, Bot m, ServerLevel lv, Runner.State s, long now) {
        craftEyes(m, lv);
        if (s.room == null && now % 10 == 0) s.room = Runner.spot(u, m, lv, st -> st.is(Blocks.END_PORTAL_FRAME), p -> true);
        if (s.room == null) {
            if (watch(u, m, lv, s, now)) return;
            if (!s.inside && Atlas.get() != null) { // sid topilgan bo'lsa ko'z otish shart emas
                BlockPos at = Atlas.get().stronghold(m.getX(), m.getZ(), p -> !s.empty.contains(p.asLong()));
                if (at != null) {
                    if (!at.equals(s.stronghold)) {
                        s.hall = s.shore = null;
                        s.landed = false;
                    }
                    s.stronghold = s.next = at;
                    s.charted = true;
                    if (Math.hypot(m.getX() - at.getX(), m.getZ() - at.getZ()) < 10) s.inside = true;
                }
            }
            if (s.charted && s.hall == null) s.hall = Atlas.get().rooms(s.stronghold, false).stream().filter(p -> !s.empty.contains(p.asLong())).findFirst().orElse(null);
            if (s.charted && s.hall != null) {
                if (s.sink.on && dive(u, m, lv, s, s.hall, now)) return;
                double far = Math.hypot(m.getX() - s.hall.getX(), m.getZ() - s.hall.getZ());
                boolean top = far > 100 || far > 16 && !Survivor.buried(lv, m) && s.shore == null && !s.landed;
                Runner.stage(u, s, top ? "Strongholdga bormoqda" : "Portal xonasiga yo'l ochmoqda", now);
                u.delver.wild = far < 60;
                if (top) {
                    march(u, m, lv, s, s.hall, 12, now);
                    return;
                }
                if (dive(u, m, lv, s, s.hall, now)) return;
                if (s.shore != null && !s.landed) {
                    Runner.stage(u, s, "Quruq joydan tushmoqda", now);
                    s.landed = march(u, m, lv, s, s.shore, 2, now) && !m.isInWater();
                    if (s.landed) u.delver.reset();
                    return;
                }
                if (u.delver.go(u, m, lv, s.hall, 1, now) == Delver.WORKING || now < s.hallAt) return;
                s.hallAt = now + 100;
                if (++s.closer > 5) { // yetdi, lekin ramka ko'rinmadi: xonama-xona qidiradi
                    s.empty.add(s.hall.asLong());
                    s.hall = s.shore = null;
                    s.landed = false;
                    s.closer = 0;
                    s.inside = true;
                }
                return;
            }
            if (s.charted && s.inside && s.wall == null && s.closer > 10) { // hisoblangan joyda yo'q ekan
                s.empty.add(s.stronghold.asLong());
                s.charted = s.inside = false;
                s.stronghold = s.next = null;
                s.closer = 0;
                return;
            }
            BlockPos seen = now % 20 == 0 ? u.sight.recall(lv, m.blockPosition(), Runner.STRONGHOLD, p -> p.getY() < 56 && p.distManhattan(m.blockPosition()) < 40, 40) : null;
            if (seen != null && s.inside && s.wall == null) s.wall = seen;
            if (s.wall != null) { // devorini ko'rdi: ichini kezadi
                Runner.stage(u, s, "Stronghold: portal xonasini qidirmoqda", now);
                rooms(u, m, lv, s, now);
                return;
            }
            if (s.inside) {
                Runner.stage(u, s, "Strongholdga kovlab tushmoqda", now);
                u.delver.wild = false;
                double d = Math.hypot(m.getX() - s.stronghold.getX(), m.getZ() - s.stronghold.getZ());
                if (u.care.gasps != s.gasps) { // shaxtani suv bosdi: boshqa joydan tushadi
                    s.gasps = u.care.gasps;
                    s.closer += 2;
                    u.delver.reset();
                }
                if (d <= 14 && s.closer % 2 == 0 && dive(u, m, lv, s, s.stronghold.atY(20), now)) return;
                int y = d > 14 ? m.getBlockY() : s.closer % 2 == 0 ? -45 : 45; // tubigacha, topilmasa yonidan yana yuqoriga
                BlockPos to = d > 14 && !Survivor.buried(lv, m) ? s.stronghold.atY((int) Pilot.surfaceY(lv, s.stronghold.getX(), s.stronghold.getZ(), 64))
                    : s.stronghold.offset(s.closer % 4 < 2 ? 4 : -9, y - 30, s.closer % 8 < 4 ? 4 : -9);
                if (u.delver.go(u, m, lv, to, 3, now) != Delver.WORKING && d <= 14) s.closer++;
                return;
            }
            Runner.stage(u, s, "Strongholdni qidirmoqda", now);
            if (s.next != null && !march(u, m, lv, s, s.next, 6, now) || s.charted) return;
            if (!lv.canSeeSky(BlockPos.containing(m.getEyePosition())) || !m.onGround() && !m.isInWater()) { // ko'zning uchishi ko'rinadigan ochiq joy kerak
                if (m.onGround() || m.isInWater()) u.delver.go(u, m, lv, m.blockPosition().atY((int) Pilot.surfaceY(lv, m.getX() + 3, m.getZ(), m.getY())).offset(3, 0, 0), 1, now);
                return;
            }
            m.getNavigation().stop();
            m.getMoveControl().halt();
            toss(m, lv, s, now);
            return;
        }
        u.delver.wild = true;
        if (Survivor.buried(lv, m) && Runner.quarry(u, m, lv, s, now, 120, 200, "End uchun blok yig'moqda")) return;
        List<BlockPos> frames = new ArrayList<>();
        BlockPos any = s.room;
        if (m.blockPosition().distManhattan(any) > 24) {
            Runner.stage(u, s, "Stronghold: portal xonasiga bormoqda", now);
            if (Math.hypot(m.getX() - any.getX(), m.getZ() - any.getZ()) > 90 && !Survivor.buried(lv, m)) Pilot.navTo(u, m, lv, any.getX(), 64, any.getZ(), now);
            else u.delver.go(u, m, lv, any.above(), 3, now);
            return;
        }
        for (BlockPos p : BlockPos.betweenClosed(any.offset(-6, 0, -6), any.offset(6, 0, 6))) if (lv.getBlockState(p).is(Blocks.END_PORTAL_FRAME)) frames.add(p.immutable());
        int cx = (int) Math.floor(frames.stream().mapToInt(BlockPos::getX).average().orElse(0) + 0.5), cz = (int) Math.floor(frames.stream().mapToInt(BlockPos::getZ).average().orElse(0) + 0.5);
        BlockPos middle = new BlockPos(cx, any.getY(), cz);
        s.counted = true;
        s.missing = (int) frames.stream().filter(p -> !lv.getBlockState(p).getValue(EndPortalFrameBlock.HAS_EYE)).count();
        Runner.stage(u, s, "End portalini ochmoqda", now);
        for (BlockPos p : frames) {
            if (lv.getBlockState(p).getValue(EndPortalFrameBlock.HAS_EYE)) continue;
            if (!Delver.reach(m, p)) {
                int r = u.delver.go(u, m, lv, p.above(), 1, now);
                if (r == Delver.WORKING) return;
                if (r == Delver.FAIL) continue;
            }
            if (now % 5 != 0) return;
            int slot = -1;
            for (int i = 0; i < 36; i++) if (m.getInventory().getItem(i).is(Items.ENDER_EYE)) slot = i;
            if (slot < 0) return;
            if (slot > 8) {
                ItemStack a = m.getInventory().getItem(slot);
                m.getInventory().setItem(slot, m.getInventory().getItem(7));
                m.getInventory().setItem(7, a);
                slot = 7;
            }
            m.getInventory().setSelectedSlot(slot);
            m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.8, p.getZ() + 0.5);
            m.gameMode.useItemOn(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(p).add(0, 0.3, 0), Direction.UP, p, false));
            m.swing(InteractionHand.MAIN_HAND);
            if (lv.getBlockState(p).is(Blocks.END_PORTAL_FRAME) && lv.getBlockState(p).getValue(EndPortalFrameBlock.HAS_EYE)) s.missing--;
            return;
        }
        if (!lv.getBlockState(middle).is(Blocks.END_PORTAL)) return;
        if (Runner.count(m, Items.WATER_BUCKET) == 0 && Runner.count(m, Items.BUCKET) > 0 && Runner.count(m, Items.BUCKET) < 90 && s.closer < 200) { // Endda minoradan sakrash uchun suv; topilmasa ham ketaveradi
            BlockPos w = u.sight.recall(lv, m.blockPosition(), st -> st.is(Blocks.WATER), p -> lv.hasChunkAt(p) && Runner.water(lv, p), 40);
            if (w != null && Delver.reach(m, w)) Runner.scoop(m, lv, w, Items.WATER_BUCKET);
            else if (w != null && s.closer++ < 200 && u.delver.go(u, m, lv, w, 2, now) == Delver.WORKING) return;
        }
        Runner.stage(u, s, "Endga kirmoqda", now);
        u.care.hunted = net.minecraft.world.entity.EntityType.SILVERFISH; // ular bilan jang qilib o'tirmay, portalga sakraydi
        u.care.huntUntil = now + 5;
        double dx = middle.getX() + 0.5 - m.getX(), dz = middle.getZ() + 0.5 - m.getZ();
        if (Math.hypot(dx, dz) < 5) {
            m.getMoveControl().setWantedPosition(middle.getX() + 0.5, m.getY() + 1, middle.getZ() + 0.5, 1.0);
            m.hop = m.horizontalCollision;
        } else {
            u.delver.go(u, m, lv, any.above(), 1, now);
        }
    }

    /** Strongholdning ko'rilmagan yo'laklari, keyin eshiklari, bo'lmasa devorini teshib narigi tomoni. */
    private static void rooms(Unit u, Bot m, ServerLevel lv, Runner.State s, long now) {
        u.delver.wild = true;
        if (s.goal == null && u.scout.wander(u, m, lv, 56, p -> {
            double d = Math.sqrt(p.distSqr(m.blockPosition())) + 1.5 * Math.abs(p.getY() - m.getY());
            boolean built = false;
            for (int i = 1; i <= 2 && !built; i++) built = laid(lv.getBlockState(p.below(i))) || laid(lv.getBlockState(p.above(i + 1)));
            return built && d < 70 ? d : Double.POSITIVE_INFINITY; // g'orga emas, g'ishtli yo'lakka
        }, now)) return;
        if (s.goal == null) {
            s.goal = u.sight.recall(lv, m.blockPosition(), st -> st.getBlock() instanceof net.minecraft.world.level.block.DoorBlock, p -> !u.wander.bad.contains(p.asLong()), 60);
            if (s.goal != null) { // eshikning ko'rilmagan tomoni
                boolean x = Gate.axis(lv.getBlockState(s.goal)) == 0;
                u.wander.bad.add(s.goal.asLong());
                u.wander.bad.add(s.goal.above().asLong());
                u.wander.bad.add(s.goal.below().asLong());
                BlockPos a = x ? s.goal.offset(3, 0, 0) : s.goal.offset(0, 0, 3), b = x ? s.goal.offset(-3, 0, 0) : s.goal.offset(0, 0, -3);
                s.goal = a.distSqr(m.blockPosition()) > b.distSqr(m.blockPosition()) ? a : b;
            } else { // devor ortida ham xona bo'lishi mumkin
                BlockPos w = u.sight.recall(lv, m.blockPosition(), Runner.STRONGHOLD, p -> !u.sight.been(lv, p), 60);
                if (w == null && s.probes < 14) { // ko'ringanlari tugadi: devorlardan nariga yo'lak kovlab ko'radi
                    double a = s.probes * 2.4, r = 14 + s.probes * 2.5;
                    s.goal = s.wall.offset((int) (Math.cos(a) * r), (s.probes++ % 3 - 1) * 6, (int) (Math.sin(a) * r));
                    return;
                }
                if (w == null) { // hammasi ko'rilgan: ko'z yana bir marta otiladi
                    s.probes = 0;
                    s.wall = s.stronghold = null;
                    s.inside = false;
                    s.next = m.blockPosition().offset(60, 0, 60);
                    s.throwsAt.clear();
                    return;
                }
                Direction in = Direction.getApproximateNearest(w.getX() + 0.5 - m.getX(), 0, w.getZ() + 0.5 - m.getZ());
                u.sight.visited(lv, w, 0);
                s.goal = w.relative(in, 2); // devorni teshib, narigi tomoniga
            }
        }
        if (u.delver.go(u, m, lv, s.goal, 1, now) == Delver.WORKING) return;
        u.sight.visited(lv, s.goal, 4);
        s.goal = null;
    }

    private static boolean laid(BlockState st) {
        return Runner.STRONGHOLD.test(st) || st.is(Blocks.OAK_PLANKS) || st.is(Blocks.SMOOTH_STONE_SLAB) || st.is(Blocks.STONE_BRICK_STAIRS) || st.is(Blocks.COBBLESTONE_STAIRS) || st.is(Blocks.BOOKSHELF);
    }
}
