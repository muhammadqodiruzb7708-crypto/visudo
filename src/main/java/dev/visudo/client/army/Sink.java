package dev.visudo.client.army;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

/**
 * Dengiz yoki ko'l ostidagi joyga tushish. O'yinchilar qiladigan usul: nafasini to'ldirib tubiga sho'ng'iydi, uch blok kovlab kiradi va
 * boshi ustini tosh bilan berkitadi. Shundan keyin quruq tosh ichida turadi va {@link Delver} oddiy yo'l ochadi.
 */
final class Sink {
    private static final int DEEP = 3;
    /** Hozir shu ish bilan band: {@link Care} nafas uchun tepaga olib chiqib ketmasin. */
    boolean on;
    private boolean down;
    private int bed, tries;
    private double x, z;
    private long sealed;

    /** {@code hurry} - nafasi tugayapti: tepaga chiqmasdan darhol pastga kovlaydi. */
    void start(Bot m, boolean hurry) {
        on = true;
        down = hurry;
        bed = Integer.MIN_VALUE;
        sealed = 0;
        x = m.getBlockX() + 0.5;
        z = m.getBlockZ() + 0.5;
    }

    void stop() {
        on = false;
    }

    /** True - hali ishlamoqda; false - tugadi (yoki bu yerda bo'lmadi). */
    boolean tick(Unit u, Bot m, ServerLevel lv, long now) {
        m.getNavigation().stop();
        m.getMoveControl().halt();
        m.setTarget(null);
        if (sealed > 0) {
            // ichida qolgan suv oqib ketsin, nafasi ham to'lsin: naridagi g'orni ham suv bosgan bo'lishi mumkin
            if ((m.isInWater() || m.getAirSupply() < m.getMaxAirSupply()) && now - sealed < 200) return true;
            tries = 0;
            on = false;
            return false;
        }
        if (!down && m.getAirSupply() < m.getMaxAirSupply() && surface(lv, m)) { // avval to'liq nafas oladi
            m.setJumping(true);
            m.hop = true;
            return true;
        }
        down = true;
        m.setJumping(false);
        Vec3 v = m.getDeltaMovement();
        m.setDeltaMovement(v.add((x - m.getX()) * 0.06, m.onGround() ? 0 : -0.04, (z - m.getZ()) * 0.06)); // o'yinchi Shift bosib cho'kkandek
        BlockPos feet = BlockPos.containing(m.getX(), m.getY() + 0.05, m.getZ()), under = feet.below();
        if (lv.getBlockState(under).getCollisionShape(lv, under).isEmpty()) return true; // cho'kmoqda
        if (bed == Integer.MIN_VALUE || leaks(lv, feet)) bed = feet.getY(); // faqat devori butun qatlamlar hisob
        if (bed - feet.getY() >= DEEP) {
            if (lv.getFluidState(feet.above(2)).isEmpty() && !lv.getBlockState(feet.above(2)).isAir() || Delver.put(m, lv, feet.above(2))) sealed = now;
            else if (++tries > 60) return give();
            return true;
        }
        if (!m.onGround()) { // suvda muallaq turib kovlash besh barobar sekin: avval oyog'i yerga tegsin
            u.wander.need = 0;
            return true;
        }
        if (Survivor.lavaNear(lv, under) || lv.getFluidState(under.below()).is(FluidTags.LAVA)) return give();
        if (Survivor.mine(u, u.wander, m, lv, under, now, true) == Survivor.FAIL) return give();
        return true;
    }

    private static boolean leaks(ServerLevel lv, BlockPos p) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (Delver.open(lv, p.relative(d))) return true;
        return false;
    }

    /** Boshi ustidagi suv ochiq havoga chiqadimi: yopiq shaxtada nafas olib kelishning iloji yo'q. */
    static boolean surface(ServerLevel lv, Bot m) {
        BlockPos p = BlockPos.containing(m.getEyePosition());
        for (int i = 0; i < 60; i++, p = p.above()) {
            if (lv.getBlockState(p).isAir()) return true;
            if (lv.getFluidState(p).isEmpty()) return false;
        }
        return false;
    }

    /** Shu ustunda bo'lmadi: keyingi safar yonidan boshlaydi. */
    private boolean give() {
        on = false;
        tries = 0;
        return false;
    }
}
