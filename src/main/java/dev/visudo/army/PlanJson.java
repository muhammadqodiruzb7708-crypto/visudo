package dev.visudo.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads a plan from JSON and makes it safe to run: invalid jobs are dropped, unknown dependencies removed, dependency
 * cycles broken. This is the fixed version of the Agent Hub plan normaliser: a cycle no longer wipes every dependency,
 * only the edge that closes the loop is cut.
 */
public final class PlanJson {
    private PlanJson() {
    }

    /** {@code dropped} counts jobs that were thrown away because they were invalid or too many. */
    public record Parsed(Plan plan, List<String> warnings, int dropped) {
    }

    public static Parsed parse(String text, Limits lim) {
        return parse(JsonText.extractObject(text), lim);
    }

    public static Parsed parse(JsonObject o, Limits lim) {
        List<String> warn = new ArrayList<>();
        JsonElement je = o.get("jobs");
        if (je == null || !je.isJsonArray()) throw new IllegalArgumentException("rejada \"jobs\" ro'yxati yo'q");
        String title = o.has("title") && o.get("title").isJsonPrimitive() ? o.get("title").getAsString() : "Missiya";
        List<JobSpec> raw = new ArrayList<>();
        int i = 0, dropped = 0;
        for (JsonElement e : je.getAsJsonArray()) {
            i++;
            if (!e.isJsonObject()) {
                warn.add(i + "-ish: obyekt emas, tashlandi");
                dropped++;
                continue;
            }
            JobSpec s = readJob(e.getAsJsonObject(), i, lim, warn);
            if (s != null) raw.add(s);
            else dropped++;
        }
        return finish(title, raw, lim, warn, dropped);
    }

    /** Checks and cleans specs built in code (presets). */
    public static Parsed check(String title, List<JobSpec> specs, Limits lim) {
        List<String> warn = new ArrayList<>();
        List<JobSpec> ok = new ArrayList<>();
        int i = 0, dropped = 0;
        for (JobSpec s : specs) {
            i++;
            JobSpec c = validate(s, i, lim, warn);
            if (c != null) ok.add(c);
            else dropped++;
        }
        return finish(title, ok, lim, warn, dropped);
    }

    private static Parsed finish(String title, List<JobSpec> raw, Limits lim, List<String> warn, int dropped) {
        if (raw.size() > lim.maxJobs()) {
            warn.add("juda ko'p ish: faqat birinchi " + lim.maxJobs() + " tasi olindi");
            dropped += raw.size() - lim.maxJobs();
            raw = new ArrayList<>(raw.subList(0, lim.maxJobs()));
        }
        List<JobSpec> clean = normalize(raw, warn);
        if (clean.isEmpty()) throw new IllegalArgumentException("rejada bajariladigan ish qolmadi" + (warn.isEmpty() ? "" : " (" + warn.get(0) + ")"));
        return new Parsed(new Plan(title, clean), warn, dropped);
    }

    private static double[] numbers(JsonElement e, int min, int max) {
        if (e == null || !e.isJsonArray()) return null;
        JsonArray a = e.getAsJsonArray();
        if (a.size() < min || a.size() > max) return null;
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) {
            JsonElement x = a.get(i);
            if (!x.isJsonPrimitive() || !x.getAsJsonPrimitive().isNumber()) return null;
            double v = x.getAsDouble();
            if (Double.isNaN(v) || Double.isInfinite(v) || Math.abs(v) > 3.0e7) return null;
            out[i] = v;
        }
        return out;
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : null;
    }

    private static int intOf(JsonObject o, String k, int def) {
        JsonElement e = o.get(k);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return def;
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, Math.round(e.getAsDouble())));
    }

    private static JobSpec readJob(JsonObject o, int index, Limits lim, List<String> warn) {
        String label = index + "-ish";
        Kind kind = Kind.parse(str(o, "kind"));
        if (kind == null) {
            warn.add(label + ": noma'lum turi, tashlandi");
            return null;
        }
        String idText = str(o, "id");
        String id = idText == null || idText.isBlank() ? "j" + index : idText;
        String title = str(o, "title");
        Role role = null;
        String roleText = str(o, "role");
        if (roleText != null && !roleText.isBlank() && !roleText.equalsIgnoreCase("any")) {
            role = Role.parse(roleText);
            if (role == null) warn.add(label + ": noma'lum rol \"" + roleText + "\", istalgan birlik olinadi");
        }
        Shape shape = Shape.parse(str(o, "shape"));
        Box box = null;
        if (kind.usesBox()) {
            double[] b = numbers(o.get("box"), 6, 6);
            if (b == null) {
                warn.add(label + ": \"box\" 6 ta son bo'lishi kerak, tashlandi");
                return null;
            }
            box = new Box((int) Math.floor(b[0]), (int) Math.floor(b[1]), (int) Math.floor(b[2]),
                (int) Math.floor(b[3]), (int) Math.floor(b[4]), (int) Math.floor(b[5]));
        }
        double x = 0, y = 0, z = 0;
        if (!kind.usesBox()) {
            double[] at = numbers(o.get("at"), 3, 3);
            if (at == null) {
                warn.add(label + ": \"at\" 3 ta son [x,y,z] bo'lishi kerak, tashlandi");
                return null;
            }
            x = at[0];
            y = at[1];
            z = at[2];
        }
        List<String> deps = new ArrayList<>();
        JsonElement de = o.has("dependsOn") ? o.get("dependsOn") : o.get("deps");
        if (de != null && de.isJsonArray()) for (JsonElement d : de.getAsJsonArray()) if (d.isJsonPrimitive()) deps.add(d.getAsString().trim());
        int parts = intOf(o, "parts", intOf(o, "count", 1));
        JobSpec s = new JobSpec(id, title, kind, role, box, shape, str(o, "block"), x, y, z,
            intOf(o, "radius", 8), intOf(o, "seconds", 60), parts, deps);
        return validate(s, index, lim, warn);
    }

    private static String blockId(String raw) {
        if (raw == null) return null;
        String t = raw.trim().toLowerCase(Locale.ROOT);
        if (t.isEmpty()) return null;
        return t.indexOf(':') < 0 ? "minecraft:" + t : t;
    }

    private static JobSpec validate(JobSpec s, int index, Limits lim, List<String> warn) {
        String label = (s.id().isBlank() ? index + "-ish" : s.id());
        int parts = Math.min(s.parts(), lim.maxParts());
        if (parts != s.parts()) warn.add(label + ": qismlar soni " + lim.maxParts() + " ga kamaytirildi");
        double radius = Math.max(2, Math.min(32, s.radius() == 0 ? 8 : s.radius()));
        int seconds = Math.max(5, Math.min(1800, s.seconds() == 0 ? 60 : s.seconds()));
        String block = s.block();
        Box box = s.box();
        if (s.kind().usesBox()) {
            if (box == null) {
                warn.add(label + ": maydon yo'q, tashlandi");
                return null;
            }
            if (box.sizeX() > lim.maxEdge() || box.sizeY() > lim.maxEdge() || box.sizeZ() > lim.maxEdge() || box.volume() > lim.maxVolume()) {
                warn.add(label + ": maydon juda katta (eng ko'pi " + lim.maxEdge() + " blok tomon, " + lim.maxVolume() + " blok hajm), tashlandi");
                return null;
            }
            if (box.y1() < lim.minY() || box.y2() > lim.maxY()) {
                warn.add(label + ": maydon dunyo balandligidan tashqarida, tashlandi");
                return null;
            }
            if (!lim.near(box.centerX(), box.centerZ())) {
                warn.add(label + ": maydon sizdan " + lim.maxDistance() + " blokdan uzoqda, tashlandi");
                return null;
            }
        } else {
            if (s.y() < lim.minY() || s.y() > lim.maxY() || !lim.near(s.x(), s.z())) {
                warn.add(label + ": nuqta ruxsat etilgan hududdan tashqarida, tashlandi");
                return null;
            }
        }
        if (s.kind() == Kind.BUILD && s.blueprint() == null) {
            block = blockId(block);
            if (block == null || !lim.blockOk().test(block)) {
                warn.add(label + ": blok \"" + s.block() + "\" ruxsat etilmagan yoki noma'lum, tashlandi");
                return null;
            }
        } else {
            block = null;
        }
        Role role = s.role();
        if (s.kind().usesBox() && role != Role.WORKER) role = Role.WORKER;
        if ((s.kind() == Kind.ATTACK_MOVE || s.kind() == Kind.GUARD) && role == Role.WORKER) role = null;
        String id = s.id().isBlank() ? "j" + index : s.id();
        String title = s.title().isBlank() ? defaultTitle(s.kind(), block) : s.title();
        if (title.length() > 60) title = title.substring(0, 60);
        return new JobSpec(id, title, s.kind(), role, box, s.shape(), block, s.x(), s.y(), s.z(), radius, seconds, parts, s.deps(), s.blueprint(), s.wet());
    }

    private static String defaultTitle(Kind k, String block) {
        return switch (k) {
            case MOVE -> "Borish";
            case ATTACK_MOVE -> "Hujum bilan borish";
            case GUARD -> "Qo'riqlash";
            case MINE -> "Qazish";
            case BUILD -> "Qurish" + (block == null ? "" : ": " + block.replace("minecraft:", ""));
        };
    }

    /** Unique ids, dependencies that exist, no self loops, no cycles. */
    public static List<JobSpec> normalize(List<JobSpec> raw, List<String> warn) {
        Set<String> used = new HashSet<>();
        List<JobSpec> named = new ArrayList<>();
        for (JobSpec s : raw) {
            String id = s.id();
            int n = 2;
            while (!used.add(id)) id = s.id() + "_" + n++;
            if (!id.equals(s.id())) warn.add("takrorlangan id \"" + s.id() + "\" -> \"" + id + "\"");
            named.add(s.withId(id, s.deps()));
        }
        Map<String, List<String>> deps = new HashMap<>();
        for (JobSpec s : named) {
            Set<String> keep = new LinkedHashSet<>();
            for (String d : s.deps()) {
                if (d.equals(s.id())) {
                    warn.add(s.id() + ": o'ziga bog'liq, olib tashlandi");
                } else if (!used.contains(d)) {
                    warn.add(s.id() + ": noma'lum bog'liqlik \"" + d + "\", olib tashlandi");
                } else {
                    keep.add(d);
                }
            }
            deps.put(s.id(), new ArrayList<>(keep));
        }
        // Cut the edge that closes each cycle (depth-first search, grey = on the current path).
        Map<String, Integer> color = new HashMap<>();
        for (JobSpec s : named) cut(s.id(), deps, color, warn);
        List<JobSpec> out = new ArrayList<>();
        for (JobSpec s : named) out.add(s.withId(s.id(), deps.get(s.id())));
        return out;
    }

    private static void cut(String id, Map<String, List<String>> deps, Map<String, Integer> color, List<String> warn) {
        if (color.getOrDefault(id, 0) == 2) return;
        color.put(id, 1);
        List<String> list = deps.get(id);
        for (int i = 0; i < list.size(); i++) {
            String d = list.get(i);
            int c = color.getOrDefault(d, 0);
            if (c == 1) {
                warn.add(id + " -> " + d + ": aylanma bog'liqlik, shu bog'liqlik olib tashlandi");
                list.remove(i--);
            } else if (c == 0) {
                cut(d, deps, color, warn);
            }
        }
        color.put(id, 2);
    }
}
