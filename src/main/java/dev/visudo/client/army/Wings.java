package dev.visudo.client.army;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Elitrada uchish: uzoq yo'lga yoki havodagi egasi ortidan. Hammasi o'yinning o'z qoidasida: sakraydi, qanotini yoyadi,
 * raketa bilan ko'tariladi va nishon ustiga pastlab qo'nadi. Ko'krak zirhi uchish vaqtida sumkada turadi, qo'ngach qaytadan kiyiladi.
 */
final class Wings {
    /** Bundan yaqin joyga piyoda boriladi. */
    static final double FAR = 48;
    private static final int CLEARANCE = 14, ROCKET_EVERY = 30, GIVE_UP = 60;
    private static final double CRUISE = 0.9;

    private Wings() {
    }

    /**
     * Bir tick uchadi. {@code start}: yerda bo'lsa uchishni boshlasinmi; {@code land}: nishonga qo'nsinmi, yo ustida aylanib tursinmi.
     * False bo'lsa bot uchmayapti va odatdagidek yurishi kerak.
     */
    static boolean tick(Bot m, ServerLevel lv, double tx, double ty, double tz, boolean start, boolean land) {
        if (!m.flying) {
            if (!start || lv.getServer().getTickCount() < m.noFlyUntil || !m.onGround() || m.getTarget() != null || slot(m, true) < 0 || slot(m, false) < 0
                || !lv.canSeeSky(m.blockPosition().above())) return false;
            swapChest(m, slot(m, true));
            m.flying = true;
            m.flyTicks = 0;
            m.rocketAt = -100;
        }
        m.getNavigation().stop();
        m.getMoveControl().halt();
        m.flyTicks++;
        double dx = tx - m.getX(), dz = tz - m.getZ(), d = Math.hypot(dx, dz);
        if (!m.isFallFlying()) {
            if (m.onGround() && m.flyTicks > 20) { // qo'ndi yoki ko'tarila olmadi
                if (d > FAR / 2) m.noFlyUntil = lv.getServer().getTickCount() + 200;
                fold(m);
                return false;
            }
            if (m.isInWater() || m.flyTicks > GIVE_UP && m.rocketAt < 0) {
                m.noFlyUntil = lv.getServer().getTickCount() + 200;
                fold(m);
                return false;
            }
            aim(m, yaw(dx, dz), -40);
            if (m.onGround()) m.hop = true;
            else if (m.getDeltaMovement().y < 0) m.tryToStartFallFlying();
            return true;
        }
        double over = m.getY() - ty;
        if (land && d < 3 && m.getY() - lv.getHeight(Heightmap.Types.MOTION_BLOCKING, m.getBlockX(), m.getBlockZ()) < 3) { // nishon ustida: qanotni yig'ib tushadi
            m.stopFallFlying();
            m.setDeltaMovement(0, Math.min(0, m.getDeltaMovement().y), 0);
            return true;
        }
        float yaw = yaw(dx, dz), pitch;
        boolean down = land && d < Math.max(12, over * 1.3) && over > 0;
        double wish = Math.max(ground(lv, m, dx, dz, d) + CLEARANCE, ty + (land ? 0 : 3));
        if (down) {
            // tik sho'ng'isa zarar oladi: baland bo'lsa nishon ustida aylanib pastlaydi, yerga yaqin joyda tumshug'ini ko'taradi
            double low = m.getY() - ground(lv, m, 0, 0, 0);
            if (d < 8 && low > 6) yaw += 75;
            pitch = low < 4 ? -8 : (float) Mth.clamp(Math.toDegrees(Math.atan2(over, Math.max(d, 8))), 10, low < 12 ? 25 : 45);
        } else {
            if (!land && d < 10) yaw += 75; // havoda kutish: nishon atrofida aylanadi
            pitch = (float) Mth.clamp((m.getY() - wish) * 3, -45, 25);
        }
        aim(m, yaw, pitch);
        double speed = m.getDeltaMovement().horizontalDistance();
        if (!down && (m.getY() < wish - 3 || speed < CRUISE) && m.flyTicks - m.rocketAt >= ROCKET_EVERY) rocket(m, lv);
        return true;
    }

    /** Yo'l ustidagi eng baland joy: 40 blok oldinga qaraydi. */
    private static double ground(ServerLevel lv, Bot m, double dx, double dz, double d) {
        double top = lv.getMinY();
        for (int k = 0; k <= 40; k += 8) {
            double f = d < 1 ? 0 : Math.min(1, k / d);
            BlockPos p = BlockPos.containing(m.getX() + dx * f, 0, m.getZ() + dz * f);
            if (lv.hasChunkAt(p)) top = Math.max(top, lv.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()));
        }
        return top;
    }

    private static float yaw(double dx, double dz) {
        return (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    private static void aim(Bot m, float yaw, float pitch) {
        m.flyYaw = yaw;
        m.flyPitch = pitch;
    }

    private static void rocket(Bot m, ServerLevel lv) {
        int i = slot(m, false);
        if (i < 0) return;
        if (i > 8) {
            ItemStack a = m.getInventory().getItem(i);
            m.getInventory().setItem(i, m.getInventory().getItem(8));
            m.getInventory().setItem(8, a);
            i = 8;
        }
        int held = m.getInventory().getSelectedSlot();
        m.getInventory().setSelectedSlot(i);
        m.gameMode.useItem(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND);
        m.getInventory().setSelectedSlot(held);
        m.rocketAt = m.flyTicks;
    }

    /** Qanotni yechib, zirhni qayta kiyadi. */
    static void fold(Bot m) {
        if (!m.flying) return;
        m.flying = false;
        if (m.isFallFlying()) m.stopFallFlying();
        for (int i = 0; i < 36; i++) {
            if (Survivor.path(m.getInventory().getItem(i).getItem()).endsWith("_chestplate")) {
                swapChest(m, i);
                return;
            }
        }
    }

    static boolean ready(Bot m) {
        return m.flying || (slot(m, true) >= 0 && slot(m, false) >= 0);
    }

    private static void swapChest(Bot m, int i) {
        if (i >= 36) return; // qanot allaqachon kiyilgan
        ItemStack was = m.getItemBySlot(EquipmentSlot.CHEST), now = m.getInventory().getItem(i);
        m.getInventory().setItem(i, was);
        m.setItemSlot(EquipmentSlot.CHEST, now);
    }

    /** Elitra (36 - kiyib olingan) yoki raketa turgan joy; yo'q bo'lsa -1. */
    private static int slot(Bot m, boolean elytra) {
        if (elytra && usable(m.getItemBySlot(EquipmentSlot.CHEST))) return 36;
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            if (elytra ? usable(s) : s.is(Items.FIREWORK_ROCKET)) return i;
        }
        return -1;
    }

    private static boolean usable(ItemStack s) {
        return s.is(Items.ELYTRA) && !s.nextDamageWillBreak();
    }
}
