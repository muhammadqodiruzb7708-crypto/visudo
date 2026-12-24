package dev.visudo.core.build;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Bloklar bog'liqligi bo'yicha qurish tartibi (topologik tartiblash).
 *
 * <p>Blokni qo'yish uchun ruxsat etilgan yuzlardan birida qo'shni qattiq blok bo'lishi kerak. Tayyor bloklar
 * navbatdan eng pastkisi birinchi olinadi. Navbat bo'shab, blok qolsa, eng qisqa vaqtinchalik tayanch (havzacha)
 * kenglik bo'yicha qidiruv bilan topiladi; vaqtinchalik bloklar oxirida teskari tartibda olib tashlanadi.
 */
public final class BuildPlanner {
    /** Yo'nalishlar (o'yin tartibida): past, tepa, shimol, janub, g'arb, sharq. */
    public static final int[][] DIRS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    public static final int DOWN = 1, UP = 2, NORTH = 4, SOUTH = 8, WEST = 16, EAST = 32, HORIZONTAL = 60, ANY = 63;
    private static final int MAX_SCAFFOLD_SEARCH = 4096;

    public record Pos(int x, int y, int z) {
        public Pos offset(int d) {
            return new Pos(x + DIRS[d][0], y + DIRS[d][1], z + DIRS[d][2]);
        }
    }

    /** {@code supports}: qaysi qo'shni tomonga bosib qo'yish mumkin (bit maskasi). */
    public record Target(Pos pos, int supports) {
    }

    /** {@code scaffold} true bo'lsa bu vaqtinchalik tayanch. */
    public record Step(Pos pos, boolean scaffold) {
    }

    /** {@code places}: qo'yish tartibi; {@code removals}: oxirida buziladigan tayanchlar; {@code unreachable}: qo'yib bo'lmaydiganlar. */
    public record Plan(List<Step> places, List<Pos> removals, List<Pos> unreachable) {
    }

    /** Dunyoda hozir bor bo'lgan qattiq bloklar. */
    public interface Ground {
        boolean solid(int x, int y, int z);
    }

    private BuildPlanner() {
    }

    public static Plan plan(List<Target> targets, Ground ground) {
        Map<Pos, Target> waiting = new HashMap<>();
        for (Target t : targets) waiting.put(t.pos(), t);
        Set<Pos> placed = new HashSet<>(), queued = new HashSet<>();
        PriorityQueue<Pos> ready = new PriorityQueue<>((a, b) -> a.y != b.y ? Integer.compare(a.y, b.y)
            : a.z != b.z ? Integer.compare(a.z, b.z) : Integer.compare((a.z & 1) == 0 ? a.x : -a.x, (b.z & 1) == 0 ? b.x : -b.x));
        for (Target t : targets) if (supported(t, placed, ground) && queued.add(t.pos())) ready.add(t.pos());

        List<Step> places = new ArrayList<>();
        List<Pos> scaffolds = new ArrayList<>(), unreachable = new ArrayList<>();
        List<Pos> order = new ArrayList<>(waiting.keySet());
        order.sort((a, b) -> a.y != b.y ? Integer.compare(a.y, b.y) : a.x != b.x ? Integer.compare(a.x, b.x) : Integer.compare(a.z, b.z));
        int next = 0;
        while (!waiting.isEmpty()) {
            while (!ready.isEmpty()) {
                Pos p = ready.poll();
                if (waiting.remove(p) == null) continue;
                places.add(new Step(p, false));
                placed.add(p);
                wake(p, waiting, placed, ground, queued, ready);
            }
            // Tayanchsiz qolganlar: eng pastkisidan boshlab havzacha qidiriladi.
            while (next < order.size() && !waiting.containsKey(order.get(next))) next++;
            if (next >= order.size()) break;
            Target t = waiting.get(order.get(next));
            List<Pos> path = scaffoldFor(t, waiting, placed, ground);
            if (path == null) {
                waiting.remove(t.pos());
                unreachable.add(t.pos());
                continue;
            }
            for (Pos s : path) {
                places.add(new Step(s, true));
                placed.add(s);
                scaffolds.add(s);
                wake(s, waiting, placed, ground, queued, ready);
            }
            if (queued.add(t.pos())) ready.add(t.pos());
        }
        Collections.reverse(scaffolds);
        return new Plan(List.copyOf(places), List.copyOf(scaffolds), List.copyOf(unreachable));
    }

    private static boolean solid(Pos p, Set<Pos> placed, Ground ground) {
        return placed.contains(p) || ground.solid(p.x, p.y, p.z);
    }

    private static boolean supported(Target t, Set<Pos> placed, Ground ground) {
        for (int d = 0; d < 6; d++) if ((t.supports() & 1 << d) != 0 && solid(t.pos().offset(d), placed, ground)) return true;
        return false;
    }

    private static void wake(Pos p, Map<Pos, Target> waiting, Set<Pos> placed, Ground ground, Set<Pos> queued, PriorityQueue<Pos> ready) {
        for (int d = 0; d < 6; d++) {
            Target n = waiting.get(p.offset(d));
            if (n != null && !queued.contains(n.pos()) && supported(n, placed, ground)) {
                queued.add(n.pos());
                ready.add(n.pos());
            }
        }
    }

    /** Maqsadning ruxsat etilgan tomonidan boshlab, qattiq blokka tegadigan eng qisqa bo'sh kataklar zanjiri. */
    private static List<Pos> scaffoldFor(Target t, Map<Pos, Target> waiting, Set<Pos> placed, Ground ground) {
        Map<Pos, Pos> from = new HashMap<>();
        ArrayDeque<Pos> queue = new ArrayDeque<>();
        for (int d = 0; d < 6; d++) {
            Pos n = t.pos().offset(d);
            if ((t.supports() & 1 << d) != 0 && !waiting.containsKey(n) && from.putIfAbsent(n, t.pos()) == null) queue.add(n);
        }
        while (!queue.isEmpty() && from.size() < MAX_SCAFFOLD_SEARCH) {
            Pos p = queue.poll();
            for (int d = 0; d < 6; d++) {
                Pos n = p.offset(d);
                if (solid(n, placed, ground)) {
                    List<Pos> path = new ArrayList<>();
                    for (Pos at = p; !at.equals(t.pos()); at = from.get(at)) path.add(at);
                    return path;
                }
                if (!n.equals(t.pos()) && !waiting.containsKey(n) && from.putIfAbsent(n, p) == null) queue.add(n);
            }
        }
        return null;
    }
}
