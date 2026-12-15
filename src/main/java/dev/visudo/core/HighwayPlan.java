package dev.visudo.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The shape of a straight road (a "highway") and the work still needed to make the world match it. The road starts at
 * an origin block and runs along one of the four compass directions. Each slice across the road holds a floor
 * (one block below the feet of the walker), optional rails (a wall on both outer columns, one block high) and a free
 * space above, {@code height} blocks tall. Nothing here knows Minecraft: the world is asked through {@link World}.
 */
public final class HighwayPlan {
    /** What a cell of the road is meant to be. */
    public enum Kind { FLOOR, RAIL, CLEAR }

    /** What has to be done to a cell. */
    public enum Action { DIG, PLACE, BLOCKED }

    /** The answers {@link World#look} may give. */
    public static final int AIR = 0, SOLID = 1, HARD = 2, LIQUID = 3;

    /** What is at a block: AIR (empty or replaceable), SOLID (can be dug), HARD (cannot be dug, e.g. bedrock) or LIQUID. */
    public interface World {
        int look(int x, int y, int z);
    }

    public record Cell(int x, int y, int z, Kind kind) {
    }

    public record Task(Cell cell, Action action, int slice) {
    }

    public final int ox, oy, oz, dx, dz, width, height, left, right;
    public final boolean rails;

    /**
     * @param ox origin block (x), {@code oy} the block the walker's feet are in, {@code oz} origin (z)
     * @param dx direction along x (-1, 0 or 1), {@code dz} along z; exactly one of them is not zero
     * @param width cells across, rails included (1 to 15)
     * @param height free blocks above the floor (2 to 8)
     * @param rails a one block wall on both outer columns (needs a width of 3 or more)
     */
    public HighwayPlan(int ox, int oy, int oz, int dx, int dz, int width, int height, boolean rails) {
        if (Math.abs(dx) + Math.abs(dz) != 1) throw new IllegalArgumentException("direction must be one of the four compass directions");
        if (width < 1 || width > 15) throw new IllegalArgumentException("width " + width);
        if (height < 2 || height > 8) throw new IllegalArgumentException("height " + height);
        this.ox = ox;
        this.oy = oy;
        this.oz = oz;
        this.dx = dx;
        this.dz = dz;
        this.width = width;
        this.height = height;
        this.left = (width - 1) / 2;
        this.right = width - 1 - left;
        this.rails = rails && width >= 3;
    }

    /** Sideways step to the right of the walking direction, as (x, z). */
    private int rx() {
        return -dz;
    }

    private int rz() {
        return dx;
    }

    /** The block column at slice {@code k} and sideways offset {@code j} (negative = left, positive = right). */
    public int[] column(int k, int j) {
        return new int[] {ox + dx * k + rx() * j, oz + dz * k + rz() * j};
    }

    /** All the cells of one slice: the floor, then the rails, then the free space. */
    public List<Cell> cells(int k) {
        List<Cell> out = new ArrayList<>();
        for (int j = -left; j <= right; j++) {
            int[] c = column(k, j);
            out.add(new Cell(c[0], oy - 1, c[1], Kind.FLOOR));
        }
        for (int j = -left; j <= right; j++) {
            boolean rail = rails && (j == -left || j == right);
            int[] c = column(k, j);
            if (rail) out.add(new Cell(c[0], oy, c[1], Kind.RAIL));
        }
        for (int j = -left; j <= right; j++) {
            boolean rail = rails && (j == -left || j == right);
            int[] c = column(k, j);
            for (int y = oy + (rail ? 1 : 0); y < oy + height; y++) out.add(new Cell(c[0], y, c[1], Kind.CLEAR));
        }
        return out;
    }

    /** Which slice a block column belongs to (can be negative behind the origin). */
    public int slice(int x, int z) {
        return (x - ox) * dx + (z - oz) * dz;
    }

    /** Which slice a position is in. */
    public int slice(double x, double z) {
        return slice((int) Math.floor(x), (int) Math.floor(z));
    }

    /** How far a position is to the right of the middle of the origin column (negative = left), in blocks. */
    public double lateral(double x, double z) {
        return (x - (ox + 0.5)) * rx() + (z - (oz + 0.5)) * rz();
    }

    /** The action a cell needs, or null when it is already as it should be. */
    public static Action need(Kind kind, int what) {
        if (kind == Kind.CLEAR) {
            if (what == SOLID) return Action.DIG;
            if (what == HARD) return Action.BLOCKED;
            return null;
        }
        return what == AIR || what == LIQUID ? Action.PLACE : null;
    }

    /**
     * The work for slices {@code from} to {@code to}, in the order to do it: digging first, then placing; nearer
     * slices before farther ones, floor before rails; digging from the top down.
     */
    public List<Task> tasks(int from, int to, World w) {
        List<Task> out = new ArrayList<>();
        for (int k = from; k <= to; k++) {
            for (Cell c : cells(k)) {
                Action a = need(c.kind(), w.look(c.x(), c.y(), c.z()));
                if (a != null) out.add(new Task(c, a, k));
            }
        }
        out.sort(Comparator.<Task>comparingInt(t -> t.action() == Action.PLACE ? 1 : 0)
            .thenComparingInt(Task::slice)
            .thenComparingInt(t -> t.cell().kind().ordinal())
            .thenComparingInt(t -> -t.cell().y()));
        return out;
    }

    /** True when a slice needs no more work. */
    public boolean done(int k, World w) {
        return tasks(k, k, w).isEmpty();
    }

    /** How many slices from the origin on are complete (counting stops at the first unfinished one or at {@code limit}). */
    public int completed(World w, int limit) {
        int k = 0;
        while (k < limit && done(k, w)) k++;
        return k;
    }
}
