package dev.visudo.core.combat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Bir nechta dushmanni xavfiga qarab tartiblaydi, ikki tomondan qisilishni aniqlaydi va eng bo'sh yo'nalishni
 * topadi. Yo'nalish tekislikni vaznli Voronoi usulida bo'lib tanlanadi: nuqtagacha {@code masofa / vazn} eng kichik
 * dushman o'sha nuqtaga "egalik qiladi"; eng yaxshi nuqta — egasi eng uzoq bo'lgani. Kuchli dushmanning hududi katta.
 */
public final class ThreatMatrix {
    /** Ikki dushman orasidagi burchak shundan katta bo'lsa va ikkalasi yaqin bo'lsa — qisilish. */
    public static final double SANDWICH_ANGLE = 135, SANDWICH_RANGE = 8;
    /** Qochish nuqtasigacha masofa va dushman qayerga borishini hisoblash vaqti. */
    public static final double ESCAPE_DISTANCE = 5;
    public static final int LOOK_AHEAD = 10, HEADINGS = 16;

    /** {@code attack} — qo'lidagi quroli bilan bir zarbasi; {@code vx, vz} — blok/tik. */
    public record Foe(int id, double x, double z, double vx, double vz, double health, double armor, double attack) {
    }

    public record Rated(Foe foe, double score, double distance) {
    }

    /** Qochish yo'nalishi (o'yin yaw burchagi) va undagi vaznli bo'shliq. */
    public record Escape(double yaw, double x, double z, double clearance) {
    }

    /** Yo'nalish bo'yicha yurib bo'ladimi (devor yoki jar yo'qmi). */
    public interface Walkable {
        boolean to(double x, double z);
    }

    private ThreatMatrix() {
    }

    /**
     * Xavf bahosi: zarba kuchi × chidamlilik × yaqinlik × yaqinlashish tezligi.
     * Zarba 1 (bo'sh qo'l) dan 10+ gacha, chidamlilik joni va zirhiga, yaqinlik {@code 1 / (1 + masofa/4)}.
     */
    public static double score(Foe f, double px, double pz) {
        double dx = px - f.x(), dz = pz - f.z(), dist = Math.hypot(dx, dz);
        double closing = dist < 1e-6 ? 0 : Math.max(0, (f.vx() * dx + f.vz() * dz) / dist);
        double toughness = 0.5 + Math.max(0, f.health()) * (1 + f.armor() / 10) / 40;
        return Math.max(1, f.attack()) * toughness * (1 / (1 + dist / 4)) * (1 + 3 * Math.min(0.5, closing)) * 10;
    }

    /** Eng xavflisi birinchi. */
    public static List<Rated> rank(List<Foe> foes, double px, double pz) {
        List<Rated> out = new ArrayList<>(foes.size());
        for (Foe f : foes) out.add(new Rated(f, score(f, px, pz), Math.hypot(f.x() - px, f.z() - pz)));
        out.sort(Comparator.comparingDouble(Rated::score).reversed().thenComparingInt(r -> r.foe().id()));
        return out;
    }

    public static boolean sandwiched(List<Rated> foes, double px, double pz) {
        for (int i = 0; i < foes.size(); i++) {
            Rated a = foes.get(i);
            if (a.distance() > SANDWICH_RANGE) continue;
            for (int j = i + 1; j < foes.size(); j++) {
                Rated b = foes.get(j);
                if (b.distance() > SANDWICH_RANGE || a.distance() < 1e-6 || b.distance() < 1e-6) continue;
                double cos = ((a.foe().x() - px) * (b.foe().x() - px) + (a.foe().z() - pz) * (b.foe().z() - pz))
                    / (a.distance() * b.distance());
                if (Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, cos)))) >= SANDWICH_ANGLE) return true;
            }
        }
        return false;
    }

    /** 16 yo'nalishdan yurib bo'ladiganlari ichida eng bo'sh nuqtaga boradigani; hech biri bo'lmasa null. */
    public static Escape escape(List<Rated> foes, double px, double pz, Walkable walkable) {
        if (foes.isEmpty()) return null;
        double top = foes.stream().mapToDouble(Rated::score).max().orElse(1);
        Escape best = null;
        for (int i = 0; i < HEADINGS; i++) {
            double yaw = -180 + i * 360.0 / HEADINGS, rad = Math.toRadians(yaw);
            double x = px - Math.sin(rad) * ESCAPE_DISTANCE, z = pz + Math.cos(rad) * ESCAPE_DISTANCE;
            if (!walkable.to(x, z)) continue;
            double clearance = Double.MAX_VALUE;
            // Yo'lning o'rtasi ham tekshiriladi: dushman yonidan o'tib ketadigan yo'l yaxshi emas.
            for (double part : new double[] {0.5, 1}) {
                double qx = px + (x - px) * part, qz = pz + (z - pz) * part;
                for (Rated r : foes) {
                    Foe f = r.foe();
                    double weight = Math.sqrt(Math.max(0.04, r.score() / top));
                    double d = Math.hypot(qx - f.x() - f.vx() * LOOK_AHEAD * part, qz - f.z() - f.vz() * LOOK_AHEAD * part);
                    clearance = Math.min(clearance, d / weight);
                }
            }
            if (best == null || clearance > best.clearance()) best = new Escape(yaw, x, z, clearance);
        }
        return best;
    }
}
