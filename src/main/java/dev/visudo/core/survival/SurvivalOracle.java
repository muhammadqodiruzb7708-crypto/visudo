package dev.visudo.core.survival;

import java.util.Random;

/**
 * Omon yashash maslahati: keyingi harakatlarning har biri uchun tasodifiy davomlar (Monte Carlo) o'tkazadi va
 * o'rtacha natija bo'yicha eng yaxshisini tanlaydi. Bu to'liq MCTS daraxti emas: har harakat uchun yassi Monte Carlo.
 * Model soddalashtirilgan: ochlik sekin kamayadi, tunda raqiblar paydo bo'ladi, boshpana ularning zarbasini kamaytiradi.
 * Hech narsa bajarmaydi, faqat tavsiya beradi.
 */
public final class SurvivalOracle {
    public enum Action { EAT, SHELTER, FIGHT, GATHER, WAIT }

    /** Hozirgi holat: jon, ochlik (0..20), tun, raqiblar soni, qo'lda ovqat bormi, boshpana bormi. */
    public record State(int health, int food, boolean night, int threats, boolean hasFood, boolean sheltered) {
    }

    /** Natija: eng yaxshi harakat, uning o'rtacha qiymati va har harakat qiymati (ordinal bo'yicha; yaroqsizi −∞). */
    public record Result(Action best, double value, double[] values) {
    }

    public static final int MAX_HEALTH = 20, MAX_FOOD = 20;
    private static final double DEATH = -100;

    private SurvivalOracle() {
    }

    /**
     * @param rollouts har harakat uchun tasodifiy davomlar soni
     * @param seed     tasodifiy sonlar boshlang'ichi (bir xil seed — bir xil natija)
     * @param horizon  davomning necha qadamligi
     */
    public static Result plan(State s, int rollouts, long seed, int horizon) {
        Random rnd = new Random(seed);
        Action[] all = Action.values();
        double[] values = new double[all.length];
        Action best = Action.WAIT;
        double bestValue = Double.NEGATIVE_INFINITY;
        for (Action a : all) {
            if (!valid(s, a)) {
                values[a.ordinal()] = Double.NEGATIVE_INFINITY;
                continue;
            }
            double sum = 0;
            for (int r = 0; r < rollouts; r++) {
                sum += rollout(apply(s, a, rnd), horizon, rnd);
            }
            values[a.ordinal()] = sum / rollouts;
            if (values[a.ordinal()] > bestValue + 1e-9) {
                bestValue = values[a.ordinal()];
                best = a;
            }
        }
        return new Result(best, bestValue, values);
    }

    /** Ovqat yo'q yoki qorin to'la bo'lsa, ovqatlanish ma'nosiz. */
    static boolean valid(State s, Action a) {
        return a != Action.EAT || (s.hasFood() && s.food() < MAX_FOOD);
    }

    /** Harakat bajariladi, so'ng bir qadam dunyo o'zgaradi. */
    static State apply(State s, Action a, Random rnd) {
        int food = s.food(), threats = s.threats();
        boolean hasFood = s.hasFood(), sheltered = s.sheltered();
        switch (a) {
            case EAT -> {
                food = Math.min(MAX_FOOD, food + 6);
                hasFood = false;
            }
            case SHELTER -> sheltered = true;
            case FIGHT -> {
                if (threats > 0 && rnd.nextDouble() < 0.6) threats--;
            }
            case GATHER -> {
                if (rnd.nextDouble() < 0.5) hasFood = true;
            }
            case WAIT -> {
            }
        }
        return world(new State(s.health(), food, s.night(), threats, hasFood, sheltered), rnd);
    }

    /** Bir qadam o'tadi: ochlik, tiklanish/och qolish, tunda raqiblar va ularning zarbasi. */
    static State world(State s, Random rnd) {
        int health = s.health(), food = s.food(), threats = s.threats();
        if (rnd.nextDouble() < 0.5) food = Math.max(0, food - 1);
        if (food == 0) health -= 1;
        else if (food >= 18 && health < MAX_HEALTH) health += 1;
        if (s.night() && !s.sheltered() && threats < 4 && rnd.nextDouble() < 0.3) threats++;
        for (int i = 0; i < threats; i++) {
            if (s.sheltered()) {
                if (rnd.nextDouble() < 0.1) health -= 1;
            } else if (rnd.nextDouble() < 0.5) {
                health -= 2;
            }
        }
        return new State(Math.min(MAX_HEALTH, health), food, s.night(), threats, s.hasFood(), s.sheltered());
    }

    /** Tasodifiy davom: har qadamda tasodifiy yaroqli harakat. Oxirgi holatning qiymati. */
    static double rollout(State s, int horizon, Random rnd) {
        Action[] all = Action.values();
        for (int h = 0; h < horizon && s.health() > 0; h++) {
            Action a;
            do {
                a = all[rnd.nextInt(all.length)];
            } while (!valid(s, a));
            s = apply(s, a, rnd);
        }
        return value(s);
    }

    /** Holat qiymati: jon eng muhim, keyin ochlik va ovqat zaxirasi, raqiblar ayb. */
    static double value(State s) {
        if (s.health() <= 0) return DEATH;
        return s.health() * 2.0 + s.food() * 0.5 + (s.hasFood() ? 1 : 0) - s.threats() * 2.0;
    }
}
