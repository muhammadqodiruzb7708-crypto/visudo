package dev.visudo.core.route;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Ikki qatlamli (Overworld va 8 barobar qisqa Nether) Dijkstra.
 *
 * <p>Vanilla bog'lanish qoidasi: portaldan o'tganda koordinata Nether'ga kirishda /8, chiqishda *8 bo'ladi.
 * O'yin nishon atrofidagi mavjud portalni qidiradi (Overworld'da 128 blok, Nether'da 16 blok); topilmasa o'sha joyda
 * yangisini yaratadi. Vaqt = yurish masofasi / tezlik + portalda kutish + portal qurish.
 *
 * <p>Holat = (joy, qurilgan portallar soni), chunki har yangi portal 10 obsidian talab qiladi.
 * Masofa to'g'ri chiziq bo'yicha baholanadi, relyef hisobga olinmaydi.
 */
public final class PortalRouter {
    public static final double WALK_SPEED = 5.6, PORTAL_SECONDS = 4, BUILD_SECONDS = 20;
    public static final int OBSIDIAN_PER_PORTAL = 10, OVERWORLD_RADIUS = 128, NETHER_RADIUS = 16;

    public enum Kind { WALK, PORTAL, BUILD }

    /** Bitta qadam: qaysi o'lchamda, qayerga, taxminan necha soniya. */
    public record Step(Kind kind, boolean nether, int x, int z, double seconds) {
    }

    public record Route(List<Step> steps, double seconds, int obsidian) {
    }

    private record Node(boolean nether, int x, int z) {
    }

    private record State(Node node, int built) {
    }

    private record Edge(State from, Step step) {
    }

    private record Queued(State state, double cost) {
    }

    private PortalRouter() {
    }

    /** Portaldan o'tganda qayerga chiqiladi. */
    static Node exit(Node from, List<Portal> portals) {
        boolean toNether = !from.nether;
        int tx = toNether ? Math.floorDiv(from.x, 8) : from.x * 8;
        int tz = toNether ? Math.floorDiv(from.z, 8) : from.z * 8;
        int radius = toNether ? NETHER_RADIUS : OVERWORLD_RADIUS;
        Portal best = null;
        double bestD = Double.MAX_VALUE;
        for (Portal p : portals) {
            if (p.nether() != toNether || Math.abs(p.x() - tx) > radius || Math.abs(p.z() - tz) > radius) continue;
            double d = Math.hypot(p.x() - tx, p.z() - tz);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best != null ? new Node(toNether, best.x(), best.z()) : new Node(toNether, tx, tz);
    }

    public static Route find(boolean startNether, int sx, int sz, boolean goalNether, int gx, int gz,
                             List<Portal> portals, int obsidian) {
        int maxBuilds = Math.min(2, Math.max(0, obsidian) / OBSIDIAN_PER_PORTAL);
        Node start = new Node(startNether, sx, sz), goal = new Node(goalNether, gx, gz);
        List<Node> walkTo = new ArrayList<>();
        walkTo.add(goal);
        List<Node> known = new ArrayList<>();
        for (Portal p : portals) known.add(new Node(p.nether(), p.x(), p.z()));
        walkTo.addAll(known);
        // Qurish uchun nomzod joylar: turgan joy va manzilning boshqa o'lchamdagi proyeksiyasi.
        List<Node> buildAt = new ArrayList<>();
        buildAt.add(start);
        buildAt.add(goalNether ? new Node(false, gx * 8, gz * 8) : new Node(true, Math.floorDiv(gx, 8), Math.floorDiv(gz, 8)));
        if (maxBuilds > 0) walkTo.addAll(buildAt);

        Map<State, Double> cost = new HashMap<>();
        Map<State, Edge> prev = new HashMap<>();
        PriorityQueue<Queued> queue = new PriorityQueue<>((a, b) -> Double.compare(a.cost, b.cost));
        State first = new State(start, 0);
        cost.put(first, 0.0);
        queue.add(new Queued(first, 0));
        while (!queue.isEmpty()) {
            Queued q = queue.poll();
            State s = q.state;
            if (q.cost > cost.get(s)) continue;
            if (s.node.equals(goal)) return rebuild(prev, s, q.cost);
            Node n = s.node;
            for (Node t : walkTo) {
                if (t.nether != n.nether || t.equals(n)) continue;
                double sec = Math.hypot(t.x - n.x, t.z - n.z) / WALK_SPEED;
                relax(cost, prev, queue, s, new State(t, s.built), new Step(Kind.WALK, t.nether, t.x, t.z, sec), q.cost + sec);
            }
            if (known.contains(n)) {
                Node e = exit(n, portals);
                relax(cost, prev, queue, s, new State(e, s.built), new Step(Kind.PORTAL, e.nether, e.x, e.z, PORTAL_SECONDS), q.cost + PORTAL_SECONDS);
            }
            if (s.built < maxBuilds && buildAt.contains(n) && !known.contains(n)) {
                Node e = exit(n, portals);
                double sec = BUILD_SECONDS + PORTAL_SECONDS;
                relax(cost, prev, queue, s, new State(e, s.built + 1), new Step(Kind.BUILD, e.nether, e.x, e.z, sec), q.cost + sec);
            }
            // Portaldan chiqqan joydan turib ham yurish mumkin bo'lishi uchun chiqish nuqtasi oddiy tugun.
        }
        return null;
    }

    private static void relax(Map<State, Double> cost, Map<State, Edge> prev, PriorityQueue<Queued> queue,
                              State from, State to, Step step, double total) {
        Double old = cost.get(to);
        if (old != null && old <= total) return;
        cost.put(to, total);
        prev.put(to, new Edge(from, step));
        queue.add(new Queued(to, total));
    }

    private static Route rebuild(Map<State, Edge> prev, State end, double seconds) {
        List<Step> steps = new ArrayList<>();
        int built = end.built;
        for (Edge e = prev.get(end); e != null; e = prev.get(e.from)) steps.add(e.step);
        Collections.reverse(steps);
        return new Route(List.copyOf(steps), seconds, built * OBSIDIAN_PER_PORTAL);
    }
}
