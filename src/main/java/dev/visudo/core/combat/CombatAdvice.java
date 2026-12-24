package dev.visudo.core.combat;

/**
 * Jang holati bo'yicha tavsiya: qaysi rejim ma'qul. Faqat maslahat beradi, hech narsani o'zi bajarmaydi.
 * Qoidalar ustunlik tartibida: avval xavf (yong'in, lava, jon juda kam), keyin raqib qalqoni, keyin nishonni
 * tugatish, oxirida umumiy hisob. Hech narsa mos kelmasa — {@link Mode#HOLD}, ya'ni joyida turib kuzatish.
 * Maxluq yoki o'yinchi xulq-atvorini taqlid qilish bu yerda yo'q.
 */
public final class CombatAdvice {
    public enum Mode {
        /** Yaqinlashib, zarba berish. */
        RUSH("Hujum"),
        /** Masofani saqlab, davolanish yoki totem tayyorlash. */
        KITE_HEAL("Masofa va davolanish"),
        /** Raqib qalqon ko'tarib turibdi, baltada urish kerak. */
        SHIELD_BREAK("Qalqonni buzish"),
        /** Raqib qochadigan yo'lga tuzoq qo'yish. */
        TRAP("Tuzoq"),
        /** Xavfdan chiqish: yong'in, lava yoki juda kam jon. */
        DISENGAGE("Chiqish"),
        /** Hech qaysi qoida mos emas: joyida turib kuzatish. */
        HOLD("Kuzatish");

        public final String title;

        Mode(String title) {
            this.title = title;
        }
    }

    /** Jang holati. {@code distance} blokda, {@code enemyHealth} jon (yurak × 2) birligida. */
    public record Situation(double health, int totems, int pearls, boolean enemyShielding, boolean attackReady,
                            double enemyHealth, double distance, boolean hazard) {
    }

    /** Tavsiya: rejim va qisqa sabab (o'zbekcha, raqamlar bilan). */
    public record Advice(Mode mode, String reason) {
    }

    private CombatAdvice() {
    }

    public static Advice advise(Situation s) {
        if (s.hazard()) return new Advice(Mode.DISENGAGE, "yong'in yoki lava ichida");
        if (s.health() <= 6 && s.totems() == 0 && s.pearls() > 0) {
            return new Advice(Mode.DISENGAGE, "jon " + fmt(s.health()) + ", totem yo'q, marvarid bor");
        }
        if (s.health() <= 6 && s.distance() <= 3) {
            return new Advice(Mode.KITE_HEAL, "jon " + fmt(s.health()) + ", masofani oching");
        }
        if (s.enemyShielding() && s.attackReady()) {
            return new Advice(Mode.SHIELD_BREAK, "raqib qalqonda, baltani ishlating");
        }
        if (s.enemyHealth() <= 6 && s.distance() > 4 && s.distance() <= 10) {
            return new Advice(Mode.TRAP, "raqib joni " + fmt(s.enemyHealth()) + ", yo'lini to'sing");
        }
        if (s.distance() > 10) return new Advice(Mode.HOLD, "raqib uzoqda (" + fmt(s.distance()) + " blok)");
        if (s.health() >= s.enemyHealth()) {
            return new Advice(Mode.RUSH, "jon ustunligi " + fmt(s.health()) + " / " + fmt(s.enemyHealth()));
        }
        return new Advice(Mode.KITE_HEAL, "jon kam: " + fmt(s.health()) + " / " + fmt(s.enemyHealth()));
    }

    private static String fmt(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(java.util.Locale.ROOT, "%.1f", v);
    }
}
