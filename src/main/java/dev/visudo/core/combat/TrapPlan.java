package dev.visudo.core.combat;

import java.util.ArrayList;
import java.util.List;

/**
 * Qochayotgan raqib yo'liga qo'yiladigan bloklar navbati. Raqibning tezligi oxirgi holatlaridan olinadi va bir
 * necha tik oldinga uzatiladi. Navbat: bo'lajak joyiga to'r, hozirgi joyiga to'r, yo'lini to'sadigan ikki blokli
 * devor, boshi ustiga tushadigan blok (qum, shag'al, sandon).
 */
public final class TrapPlan {
    /** Qo'yishdan ta'sirgacha kutiladigan vaqt (tik). */
    public static final int LEAD_TICKS = 6;
    /** Bundan sekin (blok/tik) raqib joyida turgan hisoblanadi. */
    public static final double STILL = 0.04;

    public enum Kind { WEB, WALL, DROP }

    public record Action(Kind kind, int x, int y, int z) {
    }

    private TrapPlan() {
    }

    /**
     * @param x,y,z raqibning oyoq nuqtasi
     * @param vx,vz gorizontal tezligi (blok/tik)
     * @return muhimlik tartibidagi amallar; takror kataklar yo'q
     */
    public static List<Action> plan(double x, double y, double z, double vx, double vz, boolean web, boolean wall, boolean drop) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y + 0.01), bz = (int) Math.floor(z);
        boolean moving = Math.hypot(vx, vz) >= STILL;
        int ax = moving ? (int) Math.floor(x + vx * LEAD_TICKS) : bx;
        int az = moving ? (int) Math.floor(z + vz * LEAD_TICKS) : bz;
        List<Action> out = new ArrayList<>();
        if (web) {
            out.add(new Action(Kind.WEB, ax, by, az));
            if (ax != bx || az != bz) out.add(new Action(Kind.WEB, bx, by, bz));
        }
        if (wall && moving) {
            // Harakatning asosiy o'qi bo'yicha, bo'lajak joydan bir blok narida.
            int dx = Math.abs(vx) >= Math.abs(vz) ? (int) Math.signum(vx) : 0;
            int dz = dx == 0 ? (int) Math.signum(vz) : 0;
            out.add(new Action(Kind.WALL, ax + dx, by, az + dz));
            out.add(new Action(Kind.WALL, ax + dx, by + 1, az + dz));
        }
        if (drop) out.add(new Action(Kind.DROP, ax, by + 2, az));
        return out;
    }
}
