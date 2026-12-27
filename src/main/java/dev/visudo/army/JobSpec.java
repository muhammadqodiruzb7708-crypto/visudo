package dev.visudo.army;

import java.util.List;

/**
 * One step of a plan, before it is split between units. {@code parts} cuts a box job into slabs (one per worker) or
 * repeats a movement job for that many units. {@code deps} are ids of other specs of the same plan; a job waits until
 * every part of every spec it depends on is done. {@code blueprint} bor bo'lsa, BUILD ishi {@code box} ichidagi chizma
 * kataklarini quradi (har biri o'z bloki bilan), MINE ishi esa chizmaga allaqachon mos bloklarga tegmaydi.
 */
public record JobSpec(String id, String title, Kind kind, Role role, Box box, Shape shape, String block,
                      double x, double y, double z, double radius, int seconds, int parts, List<String> deps, Blueprint blueprint, boolean wet) {
    public JobSpec {
        deps = deps == null ? List.of() : List.copyOf(deps);
        if (parts < 1) parts = 1;
        if (shape == null) shape = Shape.SOLID;
        if (title == null) title = "";
    }

    public JobSpec(String id, String title, Kind kind, Role role, Box box, Shape shape, String block,
                   double x, double y, double z, double radius, int seconds, int parts, List<String> deps) {
        this(id, title, kind, role, box, shape, block, x, y, z, radius, seconds, parts, deps, null, false);
    }

    /** Chizmaning {@code box} ichidagi qismini qurish. */
    public static JobSpec blueprint(String id, String title, Box box, Blueprint plan, int parts, List<String> deps) {
        return new JobSpec(id, title, Kind.BUILD, Role.WORKER, box, Shape.SOLID, null, 0, 0, 0, 0, 0, parts, deps, plan, false);
    }

    /** Chizmadagi suv va lavani quyish: devorlar tayyor bo'lgandan keyin, bitta ishchi. */
    public static JobSpec pour(String id, String title, Box box, Blueprint plan, List<String> deps) {
        return new JobSpec(id, title, Kind.BUILD, Role.WORKER, box, Shape.SOLID, null, 0, 0, 0, 0, 0, 1, deps, plan, true);
    }

    /** Chizma joyini tozalash: chizmaga mos turgan bloklar qoladi, shuning uchun to'xtagan qurilishni davom ettirsa bo'ladi. */
    public static JobSpec clearFor(String id, String title, Blueprint plan, int parts, List<String> deps) {
        return new JobSpec(id, title, Kind.MINE, Role.WORKER, plan.box, Shape.SOLID, null, 0, 0, 0, 0, 0, parts, deps, plan, false);
    }

    public static JobSpec mine(String id, String title, Box box, Shape shape, int parts, List<String> deps) {
        return new JobSpec(id, title, Kind.MINE, Role.WORKER, box, shape, null, 0, 0, 0, 0, 0, parts, deps);
    }

    public static JobSpec build(String id, String title, Box box, Shape shape, String block, int parts, List<String> deps) {
        return new JobSpec(id, title, Kind.BUILD, Role.WORKER, box, shape, block, 0, 0, 0, 0, 0, parts, deps);
    }

    public static JobSpec go(String id, String title, Kind kind, Role role, double x, double y, double z, int parts, List<String> deps) {
        return new JobSpec(id, title, kind, role, null, Shape.SOLID, null, x, y, z, 0, 0, parts, deps);
    }

    public static JobSpec guard(String id, String title, Role role, double x, double y, double z, double radius, int seconds, int parts, List<String> deps) {
        return new JobSpec(id, title, Kind.GUARD, role, null, Shape.SOLID, null, x, y, z, radius, seconds, parts, deps);
    }

    public JobSpec withId(String newId, List<String> newDeps) {
        return new JobSpec(newId, title, kind, role, box, shape, block, x, y, z, radius, seconds, parts, newDeps, blueprint, wet);
    }
}
