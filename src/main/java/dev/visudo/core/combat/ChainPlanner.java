package dev.visudo.core.combat;

import dev.visudo.core.Blast;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ketma-ket 1..3 ta end kristal rejasi. Birinchi portlash to'siqni buzsa, keyingisi nishonga ko'proq zarar beradi.
 * Qadamlar orasida kamida {@link #STEP_TICKS} tik o'tadi, shunda nishonning jarohatdan keyingi himoyasi tugaydi
 * va har zarba to'liq hisoblanadi.
 * <p>Ehtiyot qoidasi: nishon zarari "aniq buziladigan" to'r ustida (pastki chegara), o'z zararingiz esa
 * "buzilishi mumkin" to'r ustida (yuqori chegara) hisoblanadi.
 */
public final class ChainPlanner {
    public static final int STEP_TICKS = 10;
    private static final int BEAM = 4;

    /** Tirik mavjudot: oyoq nuqtasi, o'lchami va himoyasi. {@code health} singdiruvchi yuraklar bilan birga. */
    public record Body(double x, double y, double z, double width, double height, double armor, double toughness,
                       double protection, boolean player, double health) {
    }

    /** Kristal qo'yiladigan obsidian yoki bedrok katagi. */
    public record Base(int x, int y, int z) {
    }

    /** Bir qadam: qayerga qo'yish va kutilayotgan zarar. */
    public record Step(Base base, double target, double self) {
    }

    public record Plan(List<Step> steps, double target, double self, boolean kills) {
        public static final Plan NONE = new Plan(List.of(), 0, 0, false);
    }

    private ChainPlanner() {
    }

    /**
     * Eng yaxshi reja. {@code bases} — qo'l yetadigan obsidian/bedrok kataklari; hozir usti yopig'i ham berilsin,
     * chunki portlash uni ochishi mumkin. Har qadamda o'zingizga {@code maxSelf} dan ko'p zarar tegmaydi va
     * jami zarardan keyin kamida yarim yurakdan ko'p joningiz qoladi.
     */
    public static Plan plan(BlastGrid grid, Body target, Body self, List<Base> bases, int steps, double maxSelf, int difficulty) {
        return search(grid, grid, target, self, bases, Math.max(1, Math.min(3, steps)), maxSelf, difficulty);
    }

    private static double damage(BlastGrid g, Body b, Base base, int difficulty) {
        double cx = base.x() + 0.5, cy = base.y() + 1, cz = base.z() + 0.5;
        double dist = Math.sqrt((b.x() - cx) * (b.x() - cx) + (b.y() - cy) * (b.y() - cy) + (b.z() - cz) * (b.z() - cz));
        if (dist > Blast.CRYSTAL_POWER * 2) return 0;
        double seen = g.exposure(cx, cy, cz, b.x(), b.y(), b.z(), b.width(), b.height());
        return Blast.toTarget(dist, seen, b.armor(), b.toughness(), b.protection(), difficulty, b.player());
    }

    private static Plan search(BlastGrid sure, BlastGrid possible, Body target, Body self, List<Base> bases, int depth,
                               double maxSelf, int difficulty) {
        List<Step> options = new ArrayList<>();
        for (Base base : bases) {
            // Kristal ustidagi katak bo'sh bo'lishi shart (aniq buzilgan bo'lsa ham bo'ladi).
            if (!sure.isAir(base.x(), base.y() + 1, base.z())) continue;
            double own = damage(possible, self, base, difficulty);
            if (own > maxSelf || own >= self.health() - 1) continue;
            options.add(new Step(base, damage(sure, target, base, difficulty), own));
        }
        // To'siqni buzadigan qadam o'zi kuchsiz bo'lishi mumkin, shuning uchun nishonga yaqinlari ham sinaladi.
        options.sort(Comparator.comparingDouble((Step s) -> s.target() - 0.5 * s.self()).reversed());
        List<Step> beam = new ArrayList<>(options.subList(0, Math.min(BEAM, options.size())));
        if (depth > 1) {
            options.stream().filter(s -> !beam.contains(s))
                .sorted(Comparator.comparingDouble(s -> distance(target, s.base()))).limit(BEAM).forEach(beam::add);
        }

        Plan best = Plan.NONE;
        for (Step s : beam) {
            boolean kills = s.target() >= target.health();
            Plan plan = new Plan(List.of(s), Math.min(s.target(), target.health()), s.self(), kills);
            if (!kills && depth > 1) {
                double cx = s.base().x() + 0.5, cy = s.base().y() + 1, cz = s.base().z() + 0.5;
                BlastGrid nextSure = sure.copy(), nextPossible = possible.copy();
                nextSure.explode(cx, cy, cz, Blast.CRYSTAL_POWER, BlastGrid.SURE);
                nextPossible.explode(cx, cy, cz, Blast.CRYSTAL_POWER, BlastGrid.POSSIBLE);
                Plan rest = search(nextSure, nextPossible, hurt(target, s.target()), hurt(self, s.self()), bases, depth - 1, maxSelf, difficulty);
                if (!rest.steps().isEmpty()) {
                    List<Step> all = new ArrayList<>();
                    all.add(s);
                    all.addAll(rest.steps());
                    plan = new Plan(all, plan.target() + rest.target(), s.self() + rest.self(), rest.kills());
                }
            }
            if (score(plan) > score(best) + 1e-9) best = plan;
        }
        return best;
    }

    /** Zarar foydali, o'z zarari yarim vaznda, har ortiqcha qadam kichik jarima, o'ldirish hammasidan ustun. */
    private static double score(Plan p) {
        if (p.steps().isEmpty()) return 0;
        return p.target() - 0.5 * p.self() - 1.0 * (p.steps().size() - 1) + (p.kills() ? 1000 - 100 * p.steps().size() : 0);
    }

    private static double distance(Body b, Base base) {
        return Math.abs(b.x() - base.x() - 0.5) + Math.abs(b.y() - base.y() - 1) + Math.abs(b.z() - base.z() - 0.5);
    }

    private static Body hurt(Body b, double damage) {
        return new Body(b.x(), b.y(), b.z(), b.width(), b.height(), b.armor(), b.toughness(), b.protection(), b.player(), b.health() - damage);
    }
}
