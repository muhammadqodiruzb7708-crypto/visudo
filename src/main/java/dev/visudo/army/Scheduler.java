package dev.visudo.army;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hands the jobs of missions to free units. A tick-driven port of the Agent Hub orchestrator: a mission is a graph of
 * jobs; a job runs when everything it depends on is done; a failed job is tried again on a different unit (a unit of
 * the fallback role if none of its own role is left); a job whose dependency failed is skipped, and the skip spreads;
 * when everything is finished a reviewer may add repair jobs. It never touches the game: the game layer tells it which
 * units are free and reports how jobs ended.
 */
public final class Scheduler {
    public enum Status {
        PENDING, RUNNING, DONE, FAILED, SKIPPED, CANCELLED;

        public boolean terminal() {
            return this == DONE || this == FAILED || this == SKIPPED || this == CANCELLED;
        }
    }

    public enum MissionStatus { RUNNING, DONE, PARTIAL, FAILED, CANCELLED }

    /** How a unit's work on a job ended. FATAL is a failure no other unit could fix (no materials, for example). */
    public enum Result { DONE, FAILED, FATAL, RELEASED }

    public record Config(int maxAttempts, int maxReviewRounds, int jobTimeoutTicks) {
        public static Config defaults() {
            return new Config(3, 2, 0);
        }
    }

    /** What the scheduler needs to know about a unit. {@code free} means it may take a new job. */
    public record UnitView(String id, Role role, double x, double y, double z, boolean free) {
    }

    public record Assignment(Job job, String unitId) {
    }

    public record TickResult(List<Assignment> assignments, List<String> releases) {
    }

    public record Event(long seq, long tick, String type, int mission, int job, String unit, String text) {
    }

    public interface Reviewer {
        /** Looks at the finished mission (in the world) and returns repair jobs, or an empty list. */
        List<JobSpec> review(Mission mission);
    }

    public static final class Job {
        public final int id;
        public final int mission;
        public final String key;
        public final JobSpec spec;
        /** The slab of the spec's box this job works on (box jobs only). */
        public final Box box;
        public final double ax, ay, az;
        public final List<Integer> deps = new ArrayList<>();
        private Status status = Status.PENDING;
        private int attempts;
        private String unit;
        private final Set<String> excluded = new HashSet<>();
        private int done, total;
        private String note = "";
        private long startedTick;

        Job(int id, int mission, String key, JobSpec spec, Box box, double ax, double ay, double az) {
            this.id = id;
            this.mission = mission;
            this.key = key;
            this.spec = spec;
            this.box = box;
            this.ax = ax;
            this.ay = ay;
            this.az = az;
        }

        public Status status() {
            return status;
        }

        public int attempts() {
            return attempts;
        }

        public String unit() {
            return unit;
        }

        public int done() {
            return done;
        }

        public int total() {
            return total;
        }

        public String note() {
            return note;
        }
    }

    public static final class Mission {
        public final int id;
        public final String title;
        public final long created;
        public final int maxUnits;
        private final List<Job> jobs = new ArrayList<>();
        private MissionStatus status = MissionStatus.RUNNING;
        private int reviewRounds;

        Mission(int id, String title, long created, int maxUnits) {
            this.id = id;
            this.title = title;
            this.created = created;
            this.maxUnits = maxUnits;
        }

        public List<Job> jobs() {
            return java.util.Collections.unmodifiableList(jobs);
        }

        public MissionStatus status() {
            return status;
        }

        public int reviewRounds() {
            return reviewRounds;
        }

        public int doneJobs() {
            int n = 0;
            for (Job j : jobs) if (j.status == Status.DONE) n++;
            return n;
        }
    }

    private final Config cfg;
    private final List<Mission> missions = new ArrayList<>();
    private final Map<Integer, Job> jobsById = new HashMap<>();
    private final Deque<Event> events = new ArrayDeque<>();
    private Reviewer reviewer;
    private int nextMission = 1, nextJob = 1;
    private long seq;

    public Scheduler(Config cfg) {
        this.cfg = cfg;
    }

    public void setReviewer(Reviewer r) {
        this.reviewer = r;
    }

    public List<Mission> missions() {
        return java.util.Collections.unmodifiableList(missions);
    }

    public Mission mission(int id) {
        for (Mission m : missions) if (m.id == id) return m;
        return null;
    }

    public Job job(int id) {
        return jobsById.get(id);
    }

    public List<Event> events() {
        return new ArrayList<>(events);
    }

    private void event(long tick, String type, int mission, int job, String unit, String text) {
        events.addLast(new Event(++seq, tick, type, mission, job, unit, text));
        while (events.size() > 300) events.removeFirst();
    }

    /** Adds a mission. The plan must already be valid (see {@link PlanJson}); unknown dependencies are ignored. */
    public Mission submit(Plan plan, long tick, int maxUnits) {
        Mission m = new Mission(nextMission++, plan.title(), tick, Math.max(0, maxUnits));
        missions.add(m);
        expand(m, plan.jobs(), "");
        event(tick, "planned", m.id, 0, null, plan.title() + ": " + m.jobs.size() + " ta ish");
        return m;
    }

    private void expand(Mission m, List<JobSpec> specs, String prefix) {
        Map<String, List<Integer>> bySpec = new LinkedHashMap<>();
        List<Job> created = new ArrayList<>();
        for (JobSpec s : specs) {
            List<Integer> ids = new ArrayList<>();
            String specKey = prefix + s.id();
            if (s.kind().usesBox() && s.box() != null) {
                List<Box> slabs = s.box().split(s.parts());
                for (int i = 0; i < slabs.size(); i++) {
                    Box b = slabs.get(i);
                    Job j = new Job(nextJob++, m.id, slabs.size() > 1 ? specKey + "#" + (i + 1) : specKey, s, b, b.centerX(), b.centerY(), b.centerZ());
                    created.add(j);
                    ids.add(j.id);
                }
            } else {
                List<double[]> slots = Formation.spread(s.x(), s.z(), s.parts(), 1.6);
                for (int i = 0; i < s.parts(); i++) {
                    double[] p = slots.get(i);
                    Job j = new Job(nextJob++, m.id, s.parts() > 1 ? specKey + "#" + (i + 1) : specKey, s, null, p[0], s.y(), p[1]);
                    created.add(j);
                    ids.add(j.id);
                }
            }
            bySpec.put(s.id(), ids);
        }
        for (Job j : created) {
            for (String d : j.spec.deps()) {
                List<Integer> dep = bySpec.get(d);
                if (dep == null) continue;
                for (int id : dep) if (id != j.id) j.deps.add(id);
            }
            jobsById.put(j.id, j);
            m.jobs.add(j);
        }
    }

    private boolean ready(Job j) {
        if (j.status != Status.PENDING) return false;
        for (int d : j.deps) if (jobsById.get(d).status != Status.DONE) return false;
        return true;
    }

    private static boolean accepts(Job j, Role r) {
        Role want = j.spec.role();
        if (want != null) return r == want || (j.attempts > 0 && want.fallbacks().contains(r));
        return switch (j.spec.kind()) {
            case MINE, BUILD -> r == Role.WORKER;
            case ATTACK_MOVE, GUARD -> r.fights();
            case MOVE -> true;
        };
    }

    /** One scheduling step. {@code units} lists every living unit the game layer knows about. */
    public TickResult tick(long now, List<UnitView> units) {
        Map<String, UnitView> byId = new HashMap<>();
        for (UnitView u : units) byId.put(u.id(), u);
        List<Assignment> out = new ArrayList<>();
        List<String> releases = new ArrayList<>();
        List<Mission> active = new ArrayList<>();
        for (Mission m : missions) if (m.status == MissionStatus.RUNNING) active.add(m);

        for (Mission m : active) {
            for (Job j : m.jobs) {
                if (j.status != Status.RUNNING) continue;
                if (!byId.containsKey(j.unit)) {
                    event(now, "lost", m.id, j.id, j.unit, j.key + ": birlik yo'qoldi, ish qayta navbatga qo'yildi");
                    j.excluded.add(j.unit);
                    j.attempts = Math.max(0, j.attempts - 1);
                    j.unit = null;
                    j.status = Status.PENDING;
                } else if (cfg.jobTimeoutTicks() > 0 && now - j.startedTick > cfg.jobTimeoutTicks()) {
                    releases.add(j.unit);
                    fail(j, "vaqt tugadi", now, false);
                }
            }
        }
        for (Mission m : active) skipBlocked(m, now);

        Map<Integer, Integer> running = new HashMap<>();
        for (Mission m : active) {
            int n = 0;
            for (Job j : m.jobs) if (j.status == Status.RUNNING) n++;
            running.put(m.id, n);
        }
        List<Job> readyJobs = new ArrayList<>();
        for (Mission m : active) for (Job j : m.jobs) if (ready(j)) readyJobs.add(j);
        readyJobs.sort(Comparator.comparingInt((Job j) -> j.mission).thenComparingInt(j -> j.id));
        Set<String> taken = new HashSet<>();
        for (Job j : readyJobs) {
            Mission m = mission(j.mission);
            if (m.maxUnits > 0 && running.get(m.id) >= m.maxUnits) continue;
            UnitView best = null;
            boolean bestExcluded = true;
            double bestD = Double.MAX_VALUE;
            for (UnitView u : units) {
                if (!u.free() || taken.contains(u.id()) || !accepts(j, u.role())) continue;
                boolean ex = j.excluded.contains(u.id());
                double dx = u.x() - j.ax, dz = u.z() - j.az;
                double d = dx * dx + dz * dz;
                if (best == null || (bestExcluded && !ex) || (ex == bestExcluded && d < bestD)) {
                    best = u;
                    bestExcluded = ex;
                    bestD = d;
                }
            }
            if (best == null) {
                if (j.note.isEmpty()) {
                    j.note = "bo'sh birlik kutilmoqda";
                }
                continue;
            }
            taken.add(best.id());
            j.status = Status.RUNNING;
            j.unit = best.id();
            j.attempts++;
            j.startedTick = now;
            j.note = "";
            running.merge(m.id, 1, Integer::sum);
            out.add(new Assignment(j, best.id()));
            event(now, "start", m.id, j.id, best.id(), j.key + ": " + best.id() + " boshladi" + (j.attempts > 1 ? " (" + j.attempts + "-urinish)" : ""));
        }
        for (Mission m : active) settle(m, now);
        return new TickResult(out, releases);
    }

    /** Skips pending jobs that depend on a job that can no longer succeed, and breaks dependency cycles. */
    private void skipBlocked(Mission m, long now) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (Job j : m.jobs) {
                if (j.status != Status.PENDING) continue;
                for (int d : j.deps) {
                    Status s = jobsById.get(d).status;
                    if (s == Status.FAILED || s == Status.SKIPPED || s == Status.CANCELLED) {
                        j.status = Status.SKIPPED;
                        j.note = "bog'liq ish bajarilmadi: " + jobsById.get(d).key;
                        event(now, "skip", m.id, j.id, null, j.key + ": o'tkazib yuborildi (" + jobsById.get(d).key + " bajarilmadi)");
                        changed = true;
                        break;
                    }
                }
            }
        }
        boolean live = false, blocked = false;
        for (Job j : m.jobs) {
            if (j.status == Status.RUNNING || ready(j)) live = true;
            else if (j.status == Status.PENDING) blocked = true;
        }
        if (!live && blocked) {
            for (Job j : m.jobs) {
                if (j.status != Status.PENDING) continue;
                j.status = Status.SKIPPED;
                j.note = "bog'liqlik aylanasi";
                event(now, "skip", m.id, j.id, null, j.key + ": bog'liqlik aylanasi, o'tkazib yuborildi");
            }
        }
    }

    private void fail(Job j, String note, long now, boolean fatal) {
        String unit = j.unit;
        j.note = note;
        j.unit = null;
        if (!fatal && j.attempts < cfg.maxAttempts()) {
            j.excluded.add(unit);
            j.status = Status.PENDING;
            event(now, "retry", j.mission, j.id, unit, j.key + ": " + note + ", boshqa birlik bilan qayta uriniladi");
        } else {
            j.status = Status.FAILED;
            event(now, "fail", j.mission, j.id, unit, j.key + ": bajarilmadi (" + note + ")");
        }
    }

    /** The game layer says how a running job ended. Reports for jobs that are not running are ignored. */
    public void report(int jobId, Result result, String note, long now) {
        Job j = jobsById.get(jobId);
        if (j == null || j.status != Status.RUNNING) return;
        String text = note == null ? "" : note;
        switch (result) {
            case DONE -> {
                j.status = Status.DONE;
                j.done = Math.max(j.done, j.total);
                String unit = j.unit;
                j.unit = null;
                event(now, "done", j.mission, j.id, unit, j.key + ": tayyor");
            }
            case FAILED -> fail(j, text.isEmpty() ? "xato" : text, now, false);
            case FATAL -> fail(j, text.isEmpty() ? "davom etib bo'lmaydi" : text, now, true);
            case RELEASED -> {
                j.status = Status.PENDING;
                j.attempts = Math.max(0, j.attempts - 1);
                j.unit = null;
                event(now, "released", j.mission, j.id, null, j.key + ": birlik boshqa buyruq oldi, ish navbatga qaytdi");
            }
        }
    }

    public void progress(int jobId, int done, int total) {
        Job j = jobsById.get(jobId);
        if (j == null) return;
        j.done = done;
        j.total = total;
    }

    /** Cancels a mission; returns the units that were working on it so the game layer can stop them. */
    public List<String> cancel(int missionId, long now) {
        List<String> units = new ArrayList<>();
        Mission m = mission(missionId);
        if (m == null || m.status != MissionStatus.RUNNING) return units;
        for (Job j : m.jobs) {
            if (j.status == Status.RUNNING) units.add(j.unit);
            if (!j.status.terminal()) {
                j.status = Status.CANCELLED;
                j.unit = null;
            }
        }
        m.status = MissionStatus.CANCELLED;
        event(now, "cancel", m.id, 0, null, m.title + ": bekor qilindi");
        return units;
    }

    private void settle(Mission m, long now) {
        if (m.status != MissionStatus.RUNNING) return;
        boolean any = false, allDone = true, someDone = false;
        for (Job j : m.jobs) {
            if (!j.status.terminal()) return;
            any = true;
            if (j.status != Status.DONE) allDone = false;
            else someDone = true;
        }
        if (!any) return;
        if (reviewer != null && someDone && m.reviewRounds < cfg.maxReviewRounds()) {
            List<JobSpec> fix = reviewer.review(m);
            if (fix != null && !fix.isEmpty()) {
                m.reviewRounds++;
                expand(m, fix, "t" + m.reviewRounds + ":");
                event(now, "review", m.id, 0, null, "tekshiruv: " + fix.size() + " ta tuzatish ishi qo'shildi");
                return;
            }
        }
        m.status = allDone ? MissionStatus.DONE : someDone ? MissionStatus.PARTIAL : MissionStatus.FAILED;
        event(now, "final", m.id, 0, null, m.title + ": " + switch (m.status) {
            case DONE -> "tayyor";
            case PARTIAL -> "qisman bajarildi";
            default -> "bajarilmadi";
        });
    }

    /** Forgets finished missions beyond the newest {@code keep}. */
    public void prune(int keep) {
        List<Mission> finished = new ArrayList<>();
        for (Mission m : missions) if (m.status != MissionStatus.RUNNING) finished.add(m);
        int drop = finished.size() - keep;
        for (int i = 0; i < drop; i++) {
            Mission m = finished.get(i);
            missions.remove(m);
            for (Job j : m.jobs) jobsById.remove(j.id);
        }
    }
}
