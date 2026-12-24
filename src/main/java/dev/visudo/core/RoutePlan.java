package dev.visudo.core;

import dev.visudo.core.Trips.Goal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Autopilot boradigan nuqtalar ro'yxatini tuzadi. O'yin klasslariga bog'liq emas. */
public final class RoutePlan {
    private static final int EXACT = 8; // shuncha nuqtagacha hamma tartib tekshiriladi

    private RoutePlan() {
    }

    /** (x, z) atrofidagi kvadrat spiral burchaklari: oralig'i {@code spacing} blok, {@code rings} ta halqa. */
    public static List<Goal> spiral(int x, int z, int rings, int spacing, int y) {
        List<Goal> out = new ArrayList<>();
        int side = 2 * rings + 1, total = side * side - 1;
        int dx = 1, dz = 0, cx = 0, cz = 0, leg = 1, done = 0;
        while (out.size() < total) {
            cx += dx;
            cz += dz;
            out.add(new Goal(x + cx * spacing, y, z + cz * spacing));
            if (++done == leg) {
                done = 0;
                int t = dx;
                dx = -dz;
                dz = t;
                if (dz == 0) leg++;
            }
        }
        return out;
    }

    /** (x, z) dan {@code radius} ichidagi tasodifiy nuqtalar. */
    public static List<Goal> wander(int x, int z, int radius, int count, Random rnd, int y) {
        List<Goal> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            out.add(new Goal(x + rnd.nextInt(2 * radius + 1) - radius, y, z + rnd.nextInt(2 * radius + 1) - radius));
        }
        return out;
    }

    /**
     * (x, z) dan boshlab barcha nuqtalarni aylanib chiqishning qisqa tartibi (orqaga qaytmaydi). Sakkiz nuqtagacha
     * aniq eng qisqasi; ko'proq bo'lsa eng yaqin qo'shni va 2-opt: yaxshi, lekin har doim ham eng qisqa emas.
     */
    public static List<Goal> shortOrder(double x, double z, List<Goal> points) {
        if (points.size() <= EXACT) {
            List<Goal> best = new ArrayList<>(points);
            permute(x, z, new ArrayList<>(points), new ArrayList<>(), 0, best, new double[] {length(x, z, points)});
            return best;
        }
        List<Goal> left = new ArrayList<>(points), out = new ArrayList<>();
        double px = x, pz = z;
        while (!left.isEmpty()) {
            Goal next = left.get(0);
            for (Goal g : left) if (dist(px, pz, g) < dist(px, pz, next)) next = g;
            left.remove(next);
            out.add(next);
            px = next.x();
            pz = next.z();
        }
        double length = length(x, z, out);
        boolean better = true;
        for (int pass = 0; better && pass < 50; pass++) {
            better = false;
            for (int i = 0; i < out.size() - 1; i++) {
                for (int j = i + 1; j < out.size(); j++) {
                    Collections.reverse(out.subList(i, j + 1));
                    double now = length(x, z, out);
                    if (now < length - 1e-9) {
                        length = now;
                        better = true;
                    } else {
                        Collections.reverse(out.subList(i, j + 1));
                    }
                }
            }
        }
        return out;
    }

    /** Nuqtalarni berilgan tartibda bosib o'tish uzunligi. */
    public static double length(double x, double z, List<Goal> order) {
        double sum = 0;
        for (Goal g : order) {
            sum += dist(x, z, g);
            x = g.x();
            z = g.z();
        }
        return sum;
    }

    private static double dist(double x, double z, Goal g) {
        return Math.hypot(g.x() - x, g.z() - z);
    }

    private static void permute(double x, double z, List<Goal> left, List<Goal> taken, double soFar, List<Goal> best, double[] bestLength) {
        if (left.isEmpty()) {
            if (soFar < bestLength[0]) {
                bestLength[0] = soFar;
                best.clear();
                best.addAll(taken);
            }
            return;
        }
        for (int i = 0; i < left.size(); i++) {
            Goal g = left.remove(i);
            double next = soFar + dist(x, z, g);
            if (next < bestLength[0]) {
                taken.add(g);
                permute(g.x(), g.z(), left, taken, next, best, bestLength);
                taken.remove(taken.size() - 1);
            }
            left.add(i, g);
        }
    }
}
