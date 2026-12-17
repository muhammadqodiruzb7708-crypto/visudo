package dev.visudo.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;

/** The scheduler's missions and events as JSON for the web page. */
public final class ArmyJson {
    private ArmyJson() {
    }

    private static String keyOf(Scheduler s, int jobId) {
        Scheduler.Job j = s.job(jobId);
        return j == null ? "" : j.key;
    }

    public static JsonArray missions(Scheduler s) {
        JsonArray out = new JsonArray();
        for (Scheduler.Mission m : s.missions()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", m.id);
            o.addProperty("title", m.title);
            o.addProperty("status", m.status().name().toLowerCase(java.util.Locale.ROOT));
            o.addProperty("rounds", m.reviewRounds());
            int doneCells = 0, totalCells = 0;
            JsonArray jobs = new JsonArray();
            for (Scheduler.Job j : m.jobs()) {
                JsonObject jo = new JsonObject();
                jo.addProperty("id", j.key);
                jo.addProperty("n", j.id);
                jo.addProperty("title", j.spec.title());
                jo.addProperty("kind", j.spec.kind().key);
                jo.addProperty("role", j.spec.role() == null ? "" : j.spec.role().key);
                jo.addProperty("status", j.status().name().toLowerCase(java.util.Locale.ROOT));
                jo.addProperty("unit", j.unit() == null ? "" : j.unit());
                jo.addProperty("attempts", j.attempts());
                jo.addProperty("done", j.done());
                jo.addProperty("total", j.total());
                jo.addProperty("note", j.note());
                JsonArray deps = new JsonArray();
                for (int d : j.deps) deps.add(keyOf(s, d));
                jo.add("deps", deps);
                if (j.box != null) {
                    JsonArray b = new JsonArray();
                    for (int v : new int[] {j.box.x1(), j.box.y1(), j.box.z1(), j.box.x2(), j.box.y2(), j.box.z2()}) b.add(v);
                    jo.add("box", b);
                }
                jobs.add(jo);
                doneCells += j.status() == Scheduler.Status.DONE ? Math.max(1, j.total()) : j.done();
                totalCells += Math.max(1, j.total());
            }
            o.add("jobs", jobs);
            o.addProperty("done", m.doneJobs());
            o.addProperty("count", m.jobs().size());
            o.addProperty("progress", totalCells == 0 ? 0 : Math.round(100.0 * doneCells / totalCells));
            out.add(o);
        }
        return out;
    }

    public static JsonArray events(Scheduler s, int max) {
        List<Scheduler.Event> all = s.events();
        JsonArray out = new JsonArray();
        for (int i = Math.max(0, all.size() - max); i < all.size(); i++) {
            Scheduler.Event e = all.get(i);
            JsonObject o = new JsonObject();
            o.addProperty("seq", e.seq());
            o.addProperty("tick", e.tick());
            o.addProperty("type", e.type());
            o.addProperty("mission", e.mission());
            o.addProperty("text", e.text());
            out.add(o);
        }
        return out;
    }
}
