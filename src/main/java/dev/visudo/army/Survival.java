package dev.visudo.army;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The thinking of a survival unit, without any Minecraft in it: from what it carries (a {@link Kit}) it decides what to
 * do next, the way a new player plays: logs, planks, a crafting table, wooden tools, stone, stone tools, a furnace,
 * iron, iron tools and armour. The game side only does what this says (walks, mines, crafts, places) and reports back
 * what is in the bag.
 */
public final class Survival {
    private Survival() {
    }

    /** What a unit is told to care about. AUTO plays the whole ladder; the others stay with one resource. */
    public enum Goal {
        AUTO("auto"), WOOD("wood"), STONE("stone"), IRON("iron"), EXPLORE("explore");

        public final String key;

        Goal(String key) {
            this.key = key;
        }

        public static Goal parse(String s) {
            if (s == null) return AUTO;
            String t = s.trim().toLowerCase(Locale.ROOT);
            for (Goal g : values()) if (g.key.equals(t)) return g;
            return AUTO;
        }
    }

    /** The next thing to do. */
    public enum Act {
        WOOD, STONE, IRON, CRAFT, PLACE_TABLE, PLACE_FURNACE, GO_TABLE, GO_FURNACE, SMELT, EXPLORE
    }

    /** What a unit has, by plain counts. Tool tiers: 0 none, 1 wood, 2 stone, 3 iron. */
    public static final class Kit {
        public int log, plank, stick, cobble, coal, rawIron, iron, food;
        public int pick, axe, sword;
        public boolean helmet, chest, legs, boots;
        public int tableItems, furnaceItems;
        /** A table / furnace the unit has placed and still knows about (it may be far away). */
        public boolean hasTable, hasFurnace;
        /** One of them is within the unit's reach right now. */
        public boolean tableNear, furnaceNear;

        public Kit copy() {
            Kit k = new Kit();
            k.log = log; k.plank = plank; k.stick = stick; k.cobble = cobble; k.coal = coal; k.rawIron = rawIron; k.iron = iron; k.food = food;
            k.pick = pick; k.axe = axe; k.sword = sword;
            k.helmet = helmet; k.chest = chest; k.legs = legs; k.boots = boots;
            k.tableItems = tableItems; k.furnaceItems = furnaceItems;
            k.hasTable = hasTable; k.hasFurnace = hasFurnace; k.tableNear = tableNear; k.furnaceNear = furnaceNear;
            return k;
        }

        public int armorPieces() {
            return (helmet ? 1 : 0) + (chest ? 1 : 0) + (legs ? 1 : 0) + (boots ? 1 : 0);
        }
    }

    /** A crafting recipe by plain keys. {@code table} is true when it needs a crafting table. */
    public record Recipe(String out, int count, Map<String, Integer> in, boolean table) {
    }

    private static Recipe r(String out, int count, boolean table, Object... in) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i < in.length; i += 2) m.put((String) in[i], (Integer) in[i + 1]);
        return new Recipe(out, count, m, table);
    }

    public static final Recipe PLANK = r("plank", 4, false, "log", 1);
    public static final Recipe STICK = r("stick", 4, false, "plank", 2);
    public static final Recipe TABLE = r("crafting_table", 1, false, "plank", 4);
    public static final Recipe FURNACE = r("furnace", 1, true, "cobble", 8);

    private static final String[] TIER = {"", "wooden", "stone", "iron"};

    /** The recipe of a tool of a tier: {@code kind} is pickaxe, axe or sword. */
    public static Recipe tool(String kind, int tier) {
        String mat = tier == 1 ? "plank" : tier == 2 ? "cobble" : "iron";
        boolean sword = kind.equals("sword");
        int head = sword ? 2 : 3;
        return r(TIER[tier] + "_" + kind, 1, true, mat, head, "stick", sword ? 1 : 2);
    }

    public static Recipe armor(String piece) {
        return switch (piece) {
            case "helmet" -> r("iron_helmet", 1, true, "iron", 5);
            case "chestplate" -> r("iron_chestplate", 1, true, "iron", 8);
            case "leggings" -> r("iron_leggings", 1, true, "iron", 7);
            default -> r("iron_boots", 1, true, "iron", 4);
        };
    }

    // ---- counting ----

    /** How many of an item key the kit holds (tools and the like are not counted here). */
    public static int count(Kit k, String key) {
        return switch (key) {
            case "log" -> k.log;
            case "plank" -> k.plank;
            case "stick" -> k.stick;
            case "cobble" -> k.cobble;
            case "coal" -> k.coal;
            case "raw_iron" -> k.rawIron;
            case "iron" -> k.iron;
            default -> 0;
        };
    }

    private static void add(Kit k, String key, int n) {
        switch (key) {
            case "log" -> k.log += n;
            case "plank" -> k.plank += n;
            case "stick" -> k.stick += n;
            case "cobble" -> k.cobble += n;
            case "coal" -> k.coal += n;
            case "raw_iron" -> k.rawIron += n;
            case "iron" -> k.iron += n;
            default -> {
            }
        }
    }

    public static boolean affordable(Kit k, Recipe r) {
        for (Map.Entry<String, Integer> e : r.in().entrySet()) if (count(k, e.getKey()) < e.getValue()) return false;
        return true;
    }

    /** Spends the ingredients and adds the result to the kit (used by the tests and by the planner's look-ahead). */
    public static void apply(Kit k, Recipe r) {
        for (Map.Entry<String, Integer> e : r.in().entrySet()) add(k, e.getKey(), -e.getValue());
        String o = r.out();
        switch (o) {
            case "plank", "stick" -> add(k, o, r.count());
            case "crafting_table" -> k.tableItems++;
            case "furnace" -> k.furnaceItems++;
            case "wooden_pickaxe" -> k.pick = Math.max(k.pick, 1);
            case "stone_pickaxe" -> k.pick = Math.max(k.pick, 2);
            case "iron_pickaxe" -> k.pick = 3;
            case "wooden_axe" -> k.axe = Math.max(k.axe, 1);
            case "stone_axe" -> k.axe = Math.max(k.axe, 2);
            case "iron_axe" -> k.axe = 3;
            case "wooden_sword" -> k.sword = Math.max(k.sword, 1);
            case "stone_sword" -> k.sword = Math.max(k.sword, 2);
            case "iron_sword" -> k.sword = 3;
            case "iron_helmet" -> k.helmet = true;
            case "iron_chestplate" -> k.chest = true;
            case "iron_leggings" -> k.legs = true;
            case "iron_boots" -> k.boots = true;
            default -> {
            }
        }
    }

    // ---- what is still missing ----

    private static boolean belowIron(Kit k) {
        return k.pick < 3 || k.axe < 3 || k.sword < 3;
    }

    /** Planks (or their worth in logs) that the plan still needs. */
    public static int planksWanted(Kit k) {
        int p = 0;
        if (!k.hasTable && k.tableItems == 0) p += 4;
        if (k.pick < 1) p += 3;
        if (k.axe < 1) p += 3;
        if (k.sword < 1) p += 2;
        if (belowIron(k) && k.stick < 5) p += 4;
        return p;
    }

    public static boolean needWood(Kit k) {
        return k.log * 4 + k.plank < planksWanted(k);
    }

    /** Cobblestone the plan still needs: stone tools and a furnace. */
    public static int cobbleWanted(Kit k) {
        int c = 0;
        if (k.pick < 2) c += 3;
        if (k.axe < 2) c += 3;
        if (k.sword < 2) c += 2;
        if (!k.hasFurnace && k.furnaceItems == 0) c += 8;
        return c;
    }

    /** Iron ingots the rest of the iron kit costs. */
    public static int ironWanted(Kit k) {
        int n = 0;
        if (k.pick < 3) n += 3;
        if (k.sword < 3) n += 2;
        if (!k.chest) n += 8;
        if (!k.legs) n += 7;
        if (!k.helmet) n += 5;
        if (!k.boots) n += 4;
        if (k.axe < 3) n += 3;
        return n;
    }

    public static boolean ironDone(Kit k) {
        return ironWanted(k) == 0;
    }

    // ---- crafting ----

    /** The next recipe worth crafting right now, or null. Fighters want a sword before an axe. */
    public static Recipe nextCraft(Kit k, boolean fighter) {
        if (k.log > 0 && k.plank < planksWanted(k)) return PLANK;
        if (!k.hasTable && k.tableItems == 0 && k.plank >= 4) return TABLE;
        if (belowIron(k) && k.stick < 5 && k.plank >= 2) return STICK;
        String[] order = fighter ? new String[] {"sword", "pickaxe", "axe"} : new String[] {"pickaxe", "axe", "sword"};
        for (String kind : order) {
            int have = kind.equals("pickaxe") ? k.pick : kind.equals("axe") ? k.axe : k.sword;
            for (int tier = 3; tier > have; tier--) {
                // a stone tool is only worth making once the wooden pickaxe exists (stone needs it), iron once the stone pickaxe does
                if (tier == 3 && k.pick < 2) continue;
                if (tier == 3 && k.pick < 3 && !kind.equals("pickaxe") && !fighter) continue; // ishchining birinchi temiri cho'kichga
                if (tier == 2 && k.pick < 1) continue;
                Recipe t = tool(kind, tier);
                if (affordable(k, t)) return t;
            }
        }
        if (!k.hasFurnace && k.furnaceItems == 0 && k.pick >= 2 && k.sword >= 2 && k.axe >= 2 && affordable(k, FURNACE)) return FURNACE;
        if (k.pick >= 3) {
            String[] gear = {"chestplate", "leggings", "helmet", "boots"};
            for (String g : gear) {
                boolean have = switch (g) {
                    case "chestplate" -> k.chest;
                    case "leggings" -> k.legs;
                    case "helmet" -> k.helmet;
                    default -> k.boots;
                };
                if (!have && affordable(k, armor(g))) return armor(g);
            }
        }
        return null;
    }

    // ---- smelting fuel ----

    /** How many ingots one piece of fuel cooks; 0 when it is not fuel. */
    public static int fuelValue(String key) {
        return switch (key) {
            case "coal" -> 8;
            case "plank", "log" -> 1;
            default -> 0;
        };
    }

    /** The key of the fuel to burn next, or null when the kit has none. Coal first, then planks, then logs not needed otherwise. */
    public static String fuelToUse(Kit k) {
        if (k.coal > 0) return "coal";
        if (k.plank > planksReserve(k)) return "plank";
        if (k.log > 0) return "log";
        return null;
    }

    private static int planksReserve(Kit k) {
        return Math.max(0, planksWanted(k));
    }

    // ---- the decision ----

    /**
     * What to do now. {@code fighter} is true for soldiers and archers. The caller crafts when this says CRAFT (taking
     * {@link #nextCraft} again), walks to the table or furnace, places them, and otherwise gathers.
     */
    public static Act decide(Goal goal, Kit k, boolean fighter) {
        Recipe r = nextCraft(k, fighter);
        if (r != null) {
            if (r.table() && !k.tableNear) {
                if (k.tableItems > 0) return Act.PLACE_TABLE;
                if (k.hasTable) return Act.GO_TABLE;
                // no table yet: the plank/table crafts above come first, so planks are missing
                return Act.WOOD;
            }
            return Act.CRAFT;
        }
        if (k.tableItems > 0 && !k.tableNear) return Act.PLACE_TABLE;
        if (k.furnaceItems > 0 && !k.furnaceNear) return Act.PLACE_FURNACE;
        if (goal == Goal.EXPLORE) return Act.EXPLORE;
        if (needWood(k)) return Act.WOOD;
        if (goal == Goal.WOOD) return k.log + k.plank / 4 < 64 ? Act.WOOD : Act.EXPLORE;
        if (k.pick < 1) return Act.WOOD;
        if (goal == Goal.STONE) return k.cobble < 128 ? Act.STONE : Act.EXPLORE;
        if (k.cobble < cobbleWanted(k)) return Act.STONE;
        if (!ironDone(k)) {
            // bittalab eritib yurmaydi: keyingi buyumga yetgach, birdan eritadi
            int batch = k.pick < 3 ? 3 - k.iron : Math.min(8, ironWanted(k) - k.iron);
            boolean enough = k.rawIron >= batch || k.pick < 2 || k.furnaceNear && k.iron > 0; // boshlagan bo'lsa, oxirigacha
            if (k.rawIron > 0 && enough && (k.hasFurnace || k.furnaceItems > 0)) {
                if (fuelToUse(k) == null) return Act.WOOD;
                return k.furnaceNear ? Act.SMELT : Act.GO_FURNACE;
            }
            if (k.pick < 2) return Act.STONE;
            if (k.iron + k.rawIron < ironWanted(k)) return Act.IRON;
            // enough raw iron but no furnace yet
            return Act.STONE;
        }
        return Act.EXPLORE;
    }

    /** Short names of what the unit has achieved, in the order of the ladder (shown on the web page). */
    public static List<String> milestones(Kit k) {
        List<String> l = new ArrayList<>();
        if (k.log + k.plank + k.pick + k.axe + k.sword > 0 || k.hasTable) l.add("wood");
        if (k.hasTable) l.add("table");
        if (k.pick >= 1) l.add("wood_tools");
        if (k.cobble > 0 || k.pick >= 2) l.add("stone");
        if (k.pick >= 2) l.add("stone_tools");
        if (k.hasFurnace) l.add("furnace");
        if (k.iron + k.rawIron > 0 || k.pick >= 3 || k.axe >= 3 || k.sword >= 3 || k.armorPieces() > 0) l.add("iron");
        if (k.pick >= 3) l.add("iron_tools");
        if (k.armorPieces() > 0) l.add("armor");
        return l;
    }

    /** The name of the best armour tier worn ("iron"), or "". */
    public static String armorName(Kit k) {
        return k.armorPieces() > 0 ? "iron" : "";
    }

    /** The word for the stage a decision belongs to, for the web page. */
    public static String stage(Act a) {
        return switch (a) {
            case WOOD -> "wood";
            case STONE -> "stone";
            case IRON -> "iron";
            case CRAFT, PLACE_TABLE, GO_TABLE -> "craft";
            case PLACE_FURNACE, GO_FURNACE -> "furnace";
            case SMELT -> "smelt";
            case EXPLORE -> "explore";
        };
    }
}
