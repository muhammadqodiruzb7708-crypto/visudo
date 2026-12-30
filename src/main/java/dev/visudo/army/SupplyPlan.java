package dev.visudo.army;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Buyumni qanday topish kerakligini hisoblaydi: nimani kovlash, nimani yasash, nimani eritish. Har buyumning eng arzon yo'li
 * bir marta topiladi, keyin so'rovlar shu yo'l bo'yicha yoyiladi. O'yin sinflari yo'q; buyumlar "minecraft:" siz yoziladi.
 */
public final class SupplyPlan {
    /** {@code in} dagi har uya uchun bir nechta buyum to'g'ri kelishi mumkin (istalgan taxta, istalgan tosh). */
    public record Recipe(String out, int count, List<List<String>> in, boolean smelt) {
        public Recipe {
            in = List.copyOf(in);
            if (count < 1 || in.isEmpty()) throw new IllegalArgumentException("retsept noto'g'ri: " + out);
        }
    }

    public enum Kind { GATHER, CRAFT, SMELT }

    /** GATHER: {@code amount} dona topish. CRAFT va SMELT: {@code uses} ni sarflab, {@code amount} dona olish. */
    public record Step(Kind kind, String item, int amount, Map<String, Integer> uses) {
    }

    /** Bitta yog'och o'choqda 1.5 ta narsa eritadi. */
    private static final double SMELTS_PER_LOG = 1.5;
    private static final int SMELTS_PER_COAL = 8;
    /** Shuncha va undan ko'p narsa eritilsa, yog'och emas, ko'mir izlanadi: rudani izlab yurganda uchraydi. */
    private static final int COAL_FROM = 12;
    private static final int MAX_DEPTH = 24;

    private final Map<String, Double> gather;
    private final Map<String, Double> cost = new HashMap<>();
    private final Map<String, Recipe> best = new HashMap<>();
    private final List<String> logs = new ArrayList<>();
    private int coalFrom = COAL_FROM;

    public SupplyPlan(List<Recipe> recipes, Map<String, Double> gather) {
        this.gather = Map.copyOf(gather);
        cost.putAll(gather);
        for (String g : gather.keySet()) if (g.endsWith("_log")) logs.add(g);
        logs.sort(null);
        double fuel = logs.stream().mapToDouble(gather::get).min().orElse(Double.POSITIVE_INFINITY) / SMELTS_PER_LOG;
        // Narxlar turg'unlashguncha arzonlashtiriladi; har aylanishda kamida bitta narx kamayadi.
        for (boolean changed = true; changed; ) {
            changed = false;
            for (Recipe r : recipes) {
                double sum = r.smelt ? 2 + fuel : 1;
                for (List<String> slot : r.in) sum += slot.stream().mapToDouble(this::costOf).min().orElse(Double.POSITIVE_INFINITY);
                double each = sum / r.count;
                if (each < costOf(r.out) - 1e-9) {
                    cost.put(r.out, each);
                    best.put(r.out, r);
                    changed = true;
                }
            }
        }
    }

    private double costOf(String item) {
        return cost.getOrDefault(item, Double.POSITIVE_INFINITY);
    }

    /** Eng oson topiladigan yog'och turi. */
    public String cheapestLog() {
        return logs.stream().min(java.util.Comparator.comparingDouble(gather::get)).orElse("oak_log");
    }

    public boolean possible(String item) {
        return costOf(item) < Double.POSITIVE_INFINITY;
    }

    /** {@code n} dona {@code item} olish qadamlari, {@code stock} da borini hisobga olib; iloji bo'lmasa null. */
    public List<Step> plan(String item, int n, Map<String, Integer> stock) {
        return plan(item, n, stock, true);
    }

    /** {@code coal}: ko'p narsa eritishga ko'mir izlansinmi; topilmaydigan dunyoda (masalan, yassi) yog'och yoqiladi. */
    public List<Step> plan(String item, int n, Map<String, Integer> stock, boolean coal) {
        if (!possible(item)) return null;
        coalFrom = coal ? COAL_FROM : Integer.MAX_VALUE;
        Map<String, Integer> have = new HashMap<>(stock);
        have.remove(item); // so'ralgani yangi dona: zaxirada bori chaqiruvchi hisobida
        List<Step> out = new ArrayList<>();
        return expand(item, n, have, out, new HashSet<>(), 0) ? merge(out) : null;
    }

    /** {@code have} ga {@code n} dona item qo'shadigan qadamlarni yozadi. */
    private boolean expand(String item, int n, Map<String, Integer> have, List<Step> out, Set<String> path, int depth) {
        if (n <= 0) return true;
        if (depth > MAX_DEPTH || !path.add(item)) return false;
        Recipe r = best.get(item);
        if (r == null) {
            if (!gather.containsKey(item)) return false;
            out.add(new Step(Kind.GATHER, item, n, Map.of()));
            have.merge(item, n, Integer::sum);
            path.remove(item);
            return true;
        }
        int times = (n + r.count - 1) / r.count;
        Map<String, Integer> uses = new LinkedHashMap<>();
        for (List<String> slot : r.in) uses.merge(choose(slot, times, have, uses, path), times, Integer::sum);
        if (uses.containsKey("")) return false;
        int coal = (times + SMELTS_PER_COAL - 1) / SMELTS_PER_COAL;
        if (r.smelt && have.getOrDefault("coal", 0) >= coal + uses.getOrDefault("coal", 0)) uses.merge("coal", coal, Integer::sum);
        else if (r.smelt && times >= coalFrom && gather.containsKey("coal") && !path.contains("coal")) uses.merge("coal", coal, Integer::sum);
        else if (r.smelt && !logs.isEmpty()) uses.merge(choose(logs, 1, have, uses, path), (int) Math.ceil(times / SMELTS_PER_LOG), Integer::sum);
        // Avval hammasi tayyorlanadi, keyin sarflanadi: bitta xomashyo ikki joyga va'da qilinmaydi.
        for (Map.Entry<String, Integer> e : uses.entrySet()) {
            int own = Math.min(have.getOrDefault(e.getKey(), 0), e.getValue());
            have.merge(e.getKey(), -own, Integer::sum);
            if (own < e.getValue()) {
                if (!expand(e.getKey(), e.getValue() - own, have, out, path, depth + 1)) return false;
                have.merge(e.getKey(), own - e.getValue(), Integer::sum);
            }
        }
        out.add(new Step(r.smelt ? Kind.SMELT : Kind.CRAFT, item, times * r.count, uses));
        have.merge(item, times * r.count, Integer::sum);
        path.remove(item);
        return true;
    }

    /** Uyaga qo'yiladigan buyum: zaxirada yetarlisi bo'lsa o'sha, bo'lmasa eng arzoni. */
    private String choose(List<String> slot, int n, Map<String, Integer> have, Map<String, Integer> uses, Set<String> path) {
        String pick = "";
        double low = Double.POSITIVE_INFINITY;
        for (String s : slot) {
            if (path.contains(s)) continue;
            double c = have.getOrDefault(s, 0) >= n + uses.getOrDefault(s, 0) ? 0 : costOf(s);
            if (c < low) {
                low = c;
                pick = s;
            }
        }
        return pick;
    }

    /** Bir xil narsani qidirishlar bittaga qo'shiladi va boshiga o'tadi: sayohat bir marta. */
    private static List<Step> merge(List<Step> steps) {
        Map<String, Integer> find = new LinkedHashMap<>();
        List<Step> out = new ArrayList<>();
        for (Step s : steps) if (s.kind == Kind.GATHER) find.merge(s.item, s.amount, Integer::sum);
        find.forEach((item, n) -> out.add(new Step(Kind.GATHER, item, n, Map.of())));
        for (Step s : steps) if (s.kind != Kind.GATHER) out.add(s);
        return out;
    }
}
