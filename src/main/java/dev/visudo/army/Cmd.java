package dev.visudo.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A command for the army. The web page sends them as JSON; the in-game commands build them directly. */
public sealed interface Cmd {
    /** Which units a command is for: explicit ids, everybody, the current selection or one role. */
    record Sel(String scope, List<String> ids, Role role) {
        public static Sel all() {
            return new Sel("all", List.of(), null);
        }

        public static Sel selected() {
            return new Sel("selected", List.of(), null);
        }

        public static Sel ids(List<String> ids) {
            return new Sel("ids", List.copyOf(ids), null);
        }

        public static Sel role(Role r) {
            return new Sel("role", List.of(), r);
        }
    }

    /** New units. With {@code survive} they start with empty hands and play the survival ladder towards {@code goal}. */
    record Spawn(Role role, int count, boolean survive, Survival.Goal goal) implements Cmd {
        public Spawn(Role role, int count) {
            this(role, count, false, Survival.Goal.AUTO);
        }
    }

    /** An order for units. {@code hasY} is false when the height is unknown (the game then takes the ground level). */
    record Give(Sel sel, OrderKind kind, boolean hasPoint, double x, double y, double z, boolean hasY,
                double radius, String target, List<double[]> points) implements Cmd {
    }

    record Mission(Plan plan, int maxUnits, List<String> warnings) implements Cmd {
    }

    record Select(Sel sel, String mode) implements Cmd {
    }

    record Cancel(int mission) implements Cmd {
    }

    record Disband(Sel sel) implements Cmd {
    }

    record Ai(String prompt) implements Cmd {
    }

    /** Runs (true) or throws away (false) the plan an AI proposed. */
    record Confirm(boolean accept) implements Cmd {
    }

    /** Tanadan tanaga: {@code unit} - birlik raqami, "next", "prev" yoki "back". */
    record Swap(String unit) implements Cmd {
    }

    /** Doimiy tansoqchilar. {@code on} false bo'lsa himoya bekor bo'ladi, botlar joyida qoladi. */
    record Squad(boolean on, int soldiers, int archers, int radius) implements Cmd {
    }

    static Cmd parse(JsonObject o, Limits lim) {
        String type = str(o, "type");
        if (type == null) throw new IllegalArgumentException("buyruq turi yo'q");
        switch (type.toLowerCase(Locale.ROOT)) {
            case "spawn": {
                Role r = Role.parse(str(o, "role"));
                if (r == null) throw new IllegalArgumentException("noma'lum rol");
                boolean survive = o.has("survive") && o.get("survive").isJsonPrimitive() && o.get("survive").getAsBoolean();
                return new Spawn(r, clamp(num(o, "count", 1), 1, 16), survive, Survival.Goal.parse(str(o, "goal")));
            }
            case "order": {
                OrderKind k = OrderKind.parse(str(o, "kind"));
                if (k == null || k == OrderKind.MINE || k == OrderKind.BUILD) throw new IllegalArgumentException("noma'lum buyruq turi");
                Sel sel = sel(o.get("units"));
                double[] at = point(o.get("at"));
                boolean needsPoint = k == OrderKind.FARM || k == OrderKind.FISH || k == OrderKind.MOVE || k == OrderKind.ATTACK_MOVE || k == OrderKind.GUARD;
                if (needsPoint && at == null) throw new IllegalArgumentException("nuqta kerak: \"at\": [x, z] yoki [x, y, z]");
                if (at != null && !lim.near(at[0], at[2])) throw new IllegalArgumentException("nuqta juda uzoqda");
                String target = k == OrderKind.SURVIVE ? Survival.Goal.parse(str(o, "goal")).key : str(o, "target");
                if (k == OrderKind.ATTACK && (target == null || target.isBlank())) throw new IllegalArgumentException("nishon kerak");
                List<double[]> pts = new ArrayList<>();
                if (k == OrderKind.PATROL) {
                    JsonElement pe = o.get("points");
                    if (pe != null && pe.isJsonArray()) for (JsonElement p : pe.getAsJsonArray()) {
                        double[] q = point(p);
                        if (q != null && lim.near(q[0], q[2])) pts.add(q);
                    }
                    if (pts.size() < 2) throw new IllegalArgumentException("patrul uchun kamida 2 nuqta kerak");
                    if (pts.size() > 12) pts = new ArrayList<>(pts.subList(0, 12));
                }
                double radius = k == OrderKind.SCOUT ? Math.max(200, Math.min(6000, dnum(o, "radius", 1500))) : Math.max(2, Math.min(32, dnum(o, "radius", 8)));
                return new Give(sel, k, at != null, at == null ? 0 : at[0], at == null ? 0 : at[1], at == null ? 0 : at[2],
                    at != null && at[3] == 1, radius, target, pts);
            }
            case "mission": {
                JsonElement pe = o.get("plan");
                int maxUnits = clamp(num(o, "maxUnits", 0), 0, 32);
                PlanJson.Parsed p = pe != null && pe.isJsonObject() ? PlanJson.parse(pe.getAsJsonObject(), lim) : preset(o, lim);
                // A plan that lost jobs on the way may do the wrong thing (dig without building), so it is refused whole.
                if (p.dropped() > 0) throw new IllegalArgumentException(p.warnings().isEmpty() ? "reja noto'g'ri" : p.warnings().get(0));
                return new Mission(p.plan(), maxUnits, p.warnings());
            }
            case "select": {
                String mode = str(o, "mode");
                if (mode == null) mode = "set";
                if (!List.of("set", "add", "remove", "toggle", "clear").contains(mode)) throw new IllegalArgumentException("noma'lum tanlash rejimi");
                return new Select(sel(o.get("units")), mode);
            }
            case "swap": {
                String unit = str(o, "unit");
                if (unit == null || !unit.matches("[A-Za-z0-9_-]{1,16}")) throw new IllegalArgumentException("birlik raqami kerak");
                return new Swap(unit);
            }
            case "squad": {
                boolean on = !o.has("on") || o.get("on").getAsBoolean();
                return new Squad(on, clamp(num(o, "soldiers", 2), 0, 16), clamp(num(o, "archers", 1), 0, 16), clamp(num(o, "radius", 16), 6, 32));
            }
            case "cancel":
                return new Cancel(num(o, "mission", 0));
            case "confirm":
                return new Confirm(true);
            case "reject":
                return new Confirm(false);
            case "disband":
                return new Disband(sel(o.get("units")));
            case "ai": {
                String prompt = str(o, "prompt");
                if (prompt == null || prompt.isBlank()) throw new IllegalArgumentException("buyruq matni bo'sh");
                if (prompt.length() > 600) throw new IllegalArgumentException("matn juda uzun (eng ko'pi 600 belgi)");
                return new Ai(prompt.trim());
            }
            default:
                throw new IllegalArgumentException("noma'lum buyruq: " + type);
        }
    }

    private static PlanJson.Parsed preset(JsonObject o, Limits lim) {
        String preset = str(o, "preset");
        if (preset == null) throw new IllegalArgumentException("\"plan\" yoki \"preset\" kerak");
        int workers = clamp(num(o, "workers", 2), 1, lim.maxParts());
        switch (preset.toLowerCase(Locale.ROOT)) {
            case "clear":
                return PlanJson.check("Tozalash", Missions.clear(box(o), workers).jobs(), lim);
            case "build": {
                Shape sh = Shape.parse(str(o, "shape"));
                Plan p = Missions.build(box(o), str(o, "block"), sh == null ? Shape.SOLID : sh, workers, !o.has("clear") || o.get("clear").getAsBoolean());
                return PlanJson.check(p.title(), p.jobs(), lim);
            }
            case "house": {
                Plan p = Missions.house(box(o), or(str(o, "wall"), "oak_planks"), or(str(o, "floor"), "stone"), or(str(o, "roof"), "oak_planks"), workers);
                return PlanJson.check(p.title(), p.jobs(), lim);
            }
            case "assault": {
                double[] at = point(o.get("at"));
                if (at == null) throw new IllegalArgumentException("nuqta kerak");
                Plan p = Missions.assault(at[0], at[1], at[2], clamp(num(o, "soldiers", 3), 0, 16), clamp(num(o, "archers", 0), 0, 16));
                return PlanJson.check(p.title(), p.jobs(), lim);
            }
            case "guard": {
                double[] at = point(o.get("at"));
                if (at == null) throw new IllegalArgumentException("nuqta kerak");
                Plan p = Missions.guardPost(at[0], at[1], at[2], dnum(o, "radius", 8), clamp(num(o, "seconds", 120), 5, 1800),
                    clamp(num(o, "soldiers", 2), 0, 16), clamp(num(o, "archers", 1), 0, 16));
                return PlanJson.check(p.title(), p.jobs(), lim);
            }
            default:
                throw new IllegalArgumentException("noma'lum missiya: " + preset);
        }
    }

    private static String or(String s, String def) {
        return s == null || s.isBlank() ? def : s;
    }

    private static Box box(JsonObject o) {
        JsonElement e = o.get("box");
        if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() != 6) throw new IllegalArgumentException("\"box\" 6 ta son bo'lishi kerak");
        JsonArray a = e.getAsJsonArray();
        int[] v = new int[6];
        for (int i = 0; i < 6; i++) {
            if (!a.get(i).isJsonPrimitive() || !a.get(i).getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("\"box\" faqat sonlardan iborat bo'lsin");
            v[i] = (int) Math.floor(a.get(i).getAsDouble());
        }
        return new Box(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    /** [x,z] or [x,y,z] -> {x, y, z, hasY}. Null when malformed. */
    private static double[] point(JsonElement e) {
        if (e == null || !e.isJsonArray()) return null;
        JsonArray a = e.getAsJsonArray();
        if (a.size() != 2 && a.size() != 3) return null;
        double[] v = new double[a.size()];
        for (int i = 0; i < v.length; i++) {
            if (!a.get(i).isJsonPrimitive() || !a.get(i).getAsJsonPrimitive().isNumber()) return null;
            v[i] = a.get(i).getAsDouble();
            if (Double.isNaN(v[i]) || Math.abs(v[i]) > 3.0e7) return null;
        }
        return v.length == 3 ? new double[] {v[0], v[1], v[2], 1} : new double[] {v[0], 0, v[1], 0};
    }

    private static Sel sel(JsonElement e) {
        if (e == null || e.isJsonNull()) return Sel.selected();
        if (e.isJsonPrimitive()) {
            String s = e.getAsString().trim().toLowerCase(Locale.ROOT);
            if (s.equals("all")) return Sel.all();
            if (s.equals("selected")) return Sel.selected();
            if (s.startsWith("role:")) {
                Role r = Role.parse(s.substring(5));
                if (r == null) throw new IllegalArgumentException("noma'lum rol");
                return Sel.role(r);
            }
            throw new IllegalArgumentException("\"units\" noto'g'ri");
        }
        if (!e.isJsonArray()) throw new IllegalArgumentException("\"units\" noto'g'ri");
        List<String> ids = new ArrayList<>();
        for (JsonElement x : e.getAsJsonArray()) {
            if (!x.isJsonPrimitive()) continue;
            String id = x.getAsString().trim();
            if (id.length() <= 16 && id.matches("[A-Za-z0-9_-]+")) ids.add(id);
            if (ids.size() >= 128) break;
        }
        return Sel.ids(ids);
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    private static int num(JsonObject o, String k, int def) {
        JsonElement e = o.get(k);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return def;
        return (int) Math.round(Math.max(-1e9, Math.min(1e9, e.getAsDouble())));
    }

    private static double dnum(JsonObject o, String k, double def) {
        JsonElement e = o.get(k);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return def;
        double v = e.getAsDouble();
        return Double.isNaN(v) ? def : v;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
