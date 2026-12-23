package dev.visudo.core;

import java.util.ArrayList;
import java.util.List;

/** The autopilot's memory of trips: queued points, patrol, history, and a few sums. Contains no game classes. */
public final class Trips {
    public record Goal(int x, int y, int z) {
    }

    private static final int HISTORY = 10;
    private final List<Goal> queue = new ArrayList<>();
    private final List<Goal> history = new ArrayList<>();
    private boolean patrol;
    private Goal origin, last;

    public void started(Goal goal, Goal from) {
        last = goal;
        origin = from;
    }

    public void add(Goal goal) {
        queue.add(goal);
    }

    public boolean togglePatrol() {
        patrol = !patrol;
        return patrol;
    }

    /** Records an arrival and returns the next point, or null when the trip is over. */
    public Goal arrived(Goal done) {
        history.add(done);
        if (history.size() > HISTORY) history.remove(0);
        if (patrol && !queue.isEmpty()) queue.add(done);
        return queue.isEmpty() ? null : queue.remove(0);
    }

    public void clear() {
        queue.clear();
        patrol = false;
    }

    public int queued() {
        return queue.size();
    }

    public boolean patrolling() {
        return patrol;
    }

    /** Where the last trip started. */
    public Goal origin() {
        return origin;
    }

    /** Where the last trip was going. */
    public Goal last() {
        return last;
    }

    public List<Goal> history() {
        return List.copyOf(history);
    }

    public static int percent(double initial, double left) {
        if (initial < 1) return 100;
        return (int) Math.round(Math.max(0, Math.min(1, 1 - left / initial)) * 100);
    }

    public static int etaSeconds(double left, double walked, int ticks) {
        double speed = ticks > 40 && walked > 2 ? walked / (ticks / 20.0) : 4.3;
        return (int) Math.ceil(left / speed);
    }

    /** The point {@code blocks} away in the direction of {@code yaw} (0 is south, -90 is east). */
    public static Goal ahead(double x, double z, double yaw, int blocks, int y) {
        double r = Math.toRadians(yaw);
        return new Goal((int) Math.floor(x - Math.sin(r) * blocks), y, (int) Math.floor(z + Math.cos(r) * blocks));
    }

    /** A horizontal coordinate of the other dimension: overworld to Nether or back. */
    public static int convert(int v, boolean toNether) {
        return toNether ? Math.floorDiv(v, 8) : v * 8;
    }
}
