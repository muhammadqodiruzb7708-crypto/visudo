package dev.visudo.army;

import java.util.ArrayList;
import java.util.List;

/** Ready-made plans. The same plans can be written by hand as JSON; these are the common ones. */
public final class Missions {
    private Missions() {
    }

    private static String shortName(String block) {
        return block == null ? "" : block.replace("minecraft:", "");
    }

    public static Plan clear(Box box, int workers) {
        return new Plan("Tozalash", List.of(JobSpec.mine("clear", "Maydonni tozalash", box, Shape.SOLID, workers, List.of())));
    }

    /** Fills (or builds the walls/floor/roof of) a box. With {@code clearFirst} the workers dig out what is in the way first. */
    public static Plan build(Box box, String block, Shape shape, int workers, boolean clearFirst) {
        List<JobSpec> jobs = new ArrayList<>();
        List<String> after = List.of();
        if (clearFirst) {
            jobs.add(JobSpec.mine("clear", "Joyni tozalash", box, shape, workers, List.of()));
            after = List.of("clear");
        }
        jobs.add(JobSpec.build("build", "Qurish: " + shortName(block), box, shape, block, workers, after));
        return new Plan("Qurilish: " + shortName(block), jobs);
    }

    /** A small house: clear, floor, walls, roof, each stage after the one before. */
    public static Plan house(Box box, String wall, String floor, String roof, int workers) {
        if (box.sizeX() < 3 || box.sizeY() < 3 || box.sizeZ() < 3) throw new IllegalArgumentException("uy kamida 3x3x3 bo'lishi kerak");
        Box floorBox = new Box(box.x1(), box.y1(), box.z1(), box.x2(), box.y1(), box.z2());
        Box wallBox = new Box(box.x1(), box.y1() + 1, box.z1(), box.x2(), box.y2() - 1, box.z2());
        Box roofBox = new Box(box.x1(), box.y2(), box.z1(), box.x2(), box.y2(), box.z2());
        return new Plan("Uy qurish", List.of(
            JobSpec.mine("clear", "Maydonni tozalash", box, Shape.SOLID, workers, List.of()),
            JobSpec.build("floor", "Pol: " + shortName(floor), floorBox, Shape.SOLID, floor, workers, List.of("clear")),
            JobSpec.build("walls", "Devorlar: " + shortName(wall), wallBox, Shape.WALLS, wall, workers, List.of("floor")),
            JobSpec.build("roof", "Tom: " + shortName(roof), roofBox, Shape.SOLID, roof, workers, List.of("walls"))));
    }

    /** Chizma qatlamlari shuncha qatordan bo'lib quriladi: ishchilar bir-biridan oldinlab ketmaydi. */
    static final int BAND = 4;

    /** Chizma bo'yicha qurilish: (kerak bo'lsa) tozalash, keyin pastdan yuqoriga qatlam-qatlam. */
    public static Plan schematic(Blueprint plan, int workers, boolean clearFirst) {
        List<JobSpec> jobs = new ArrayList<>();
        List<String> after = List.of();
        // Katta binoda qismlar ishchilardan ko'proq: qiyin qismda qolgan ishchini boshqalar bekor kutmaydi.
        int parts = Math.min(8, Math.max(workers, Math.min(workers * 2, Math.max(plan.box.sizeX(), plan.box.sizeZ()) / 4)));
        if (clearFirst) {
            jobs.add(JobSpec.clearFor("clear", "Joyni tozalash", plan, parts, List.of()));
            after = List.of("clear");
        }
        Box b = plan.box;
        for (int y = b.y1(), n = 1; y <= b.y2(); y += BAND) {
            Box band = new Box(b.x1(), y, b.z1(), b.x2(), Math.min(b.y2(), y + BAND - 1), b.z2());
            if (plan.in(band).isEmpty()) continue;
            String id = "layer" + n;
            jobs.add(JobSpec.blueprint(id, n + "-qavat: " + plan.name, band, plan, parts, after));
            after = List.of(id);
            n++;
        }
        if (plan.hasWet()) jobs.add(JobSpec.pour("water", "Suv quyish", b, plan, after));
        return new Plan("Chizma: " + plan.name, jobs);
    }

    /**
     * Chizma missiyasini poydevorli chizmaga ({@code grown}, qarang: {@link Blueprint#onBase}) o'tkazadi: tozalash eski
     * chegarada qoladi (yer kovlanmaydi), birinchi qavatdan oldin poydevor quyiladi.
     */
    public static Plan onBase(Plan p, Blueprint old, Blueprint grown) {
        Box b = grown.box;
        if (b.y1() >= old.box.y1()) return p;
        List<JobSpec> jobs = new ArrayList<>();
        for (JobSpec j : p.jobs()) {
            if (j.blueprint() != old) {
                jobs.add(j);
                continue;
            }
            JobSpec n = new JobSpec(j.id(), j.title(), j.kind(), j.role(), j.box(), j.shape(), j.block(), j.x(), j.y(), j.z(), j.radius(), j.seconds(),
                j.parts(), j.id().equals("layer1") ? List.of("base") : j.deps(), grown, j.wet());
            if (j.id().equals("layer1")) {
                jobs.add(JobSpec.blueprint("base", "Poydevor", new Box(b.x1(), b.y1(), b.z1(), b.x2(), old.box.y1() - 1, b.z2()), grown, j.parts(), j.deps()));
            }
            jobs.add(n);
        }
        return new Plan(p.title(), jobs);
    }

    public static Plan assault(double x, double y, double z, int soldiers, int archers) {
        List<JobSpec> jobs = new ArrayList<>();
        if (soldiers > 0) jobs.add(JobSpec.go("soldiers", "Askarlar hujumi", Kind.ATTACK_MOVE, Role.SOLDIER, x, y, z, soldiers, List.of()));
        if (archers > 0) jobs.add(JobSpec.go("archers", "O'qchilar hujumi", Kind.ATTACK_MOVE, Role.ARCHER, x, y, z, archers, List.of()));
        if (jobs.isEmpty()) throw new IllegalArgumentException("kamida bitta askar yoki o'qchi kerak");
        return new Plan("Hujum", jobs);
    }

    public static Plan guardPost(double x, double y, double z, double radius, int seconds, int soldiers, int archers) {
        List<JobSpec> jobs = new ArrayList<>();
        if (soldiers > 0) jobs.add(JobSpec.guard("soldiers", "Askarlar posti", Role.SOLDIER, x, y, z, radius, seconds, soldiers, List.of()));
        if (archers > 0) jobs.add(JobSpec.guard("archers", "O'qchilar posti", Role.ARCHER, x, y, z, radius, seconds, archers, List.of()));
        if (jobs.isEmpty()) throw new IllegalArgumentException("kamida bitta askar yoki o'qchi kerak");
        return new Plan("Qo'riqlash posti", jobs);
    }
}
