package dev.visudo.client.army;

import dev.visudo.army.Blueprint;
import dev.visudo.army.Box;
import dev.visudo.army.SupplyPlan;
import dev.visudo.army.Survival;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Yetishmagan qurilish materialini ishchining o'zi topadi: tabiatdan kovlaydi, o'yinning o'z retseptlari bo'yicha yasaydi va
 * eritadi. Odam qurgan binolardan hech narsa olmaydi: faqat tabiiy bloklar ro'yxati qidiriladi.
 */
final class Quartermaster {
    private static final int GIVE_UP = 7200, BLIND = 2400, DEEP = 24000, TICKS_PER_SMELT = 25, MAX_TRIP = 128;
    /** Tabiiy manbalar: buyum -> uni beradigan bloklar va bir donasining taxminiy mehnati. */
    private static final Map<String, Source> SOURCES = new LinkedHashMap<>();
    /**
     * Ko'rinmasa, qaysi balandlikdan izlanadi (o'yinchilar biladigan jadval: qaysi ruda qayerda ko'p). Ro'yxatda yo'q narsa yer
     * yuzidan qidiriladi, {@link #TOP} - tuproq ostidagi birinchi tosh.
     */
    private static final int TOP = 999;
    private static final Map<String, Integer> LEVEL = Map.ofEntries(Map.entry("cobblestone", TOP), Map.entry("coal", 45), Map.entry("raw_iron", 16), Map.entry("raw_copper", 48),
        Map.entry("raw_gold", -16), Map.entry("lapis_lazuli", 0), Map.entry("redstone", -53), Map.entry("diamond", -53), Map.entry("obsidian", -50), Map.entry("cobbled_deepslate", -8),
        Map.entry("tuff", -8), Map.entry("granite", 40), Map.entry("diorite", 40), Map.entry("andesite", 40), Map.entry("calcite", 20));
    private static SupplyPlan plan;
    private static List<SupplyPlan.Recipe> recipes = List.of();
    /** Atrofdagi daraxt turi eng arzon yog'och bo'lgan rejalar. */
    private static final Map<String, SupplyPlan> BY_WOOD = new HashMap<>();
    private static Object planOf;
    /** Qaysi buyumni kim olib kelyapti: ikki ishchi bir narsa ortidan ketmasin. */
    private static final Map<Item, Trip> CLAIMED = new HashMap<>();

    private record Source(Set<Block> blocks, double cost) {
    }

    /** RETRY - rejani boshqatdan tuzish kerak (masalan, ko'mir o'rniga yog'och bilan). */
    enum Result { WORKING, DONE, IMPOSSIBLE, RETRY }

    static {
        for (Block b : BuiltInRegistries.BLOCK) {
            String p = BuiltInRegistries.BLOCK.getKey(b).getPath();
            if ((p.endsWith("_log") || p.equals("crimson_stem") || p.equals("warped_stem")) && !p.startsWith("stripped")) source(p, p.equals("oak_log") ? 4 : 5, p);
        }
        source("dirt", 1, "dirt", "grass_block", "coarse_dirt");
        source("cobblestone", 1.5, "stone", "cobblestone");
        source("cobbled_deepslate", 4, "deepslate");
        source("coal", 6, "coal_ore", "deepslate_coal_ore");
        source("raw_iron", 9, "iron_ore", "deepslate_iron_ore");
        source("raw_copper", 7, "copper_ore", "deepslate_copper_ore");
        source("raw_gold", 22, "gold_ore", "deepslate_gold_ore");
        source("redstone", 14, "redstone_ore", "deepslate_redstone_ore");
        source("lapis_lazuli", 16, "lapis_ore", "deepslate_lapis_ore");
        source("diamond", 70, "diamond_ore", "deepslate_diamond_ore");
        source("emerald", 90, "emerald_ore", "deepslate_emerald_ore");
        source("clay_ball", 3, "clay");
        source("flint", 12, "gravel");
        source("obsidian", 80, "obsidian");
        source("quartz", 12, "nether_quartz_ore");
        for (String same : new String[] {"sand", "red_sand", "gravel", "granite", "diorite", "andesite", "tuff", "calcite", "sandstone", "red_sandstone",
            "netherrack", "blackstone", "basalt", "end_stone", "soul_sand", "moss_block", "pumpkin", "cactus", "sugar_cane", "bamboo",
            "dandelion", "poppy", "azure_bluet", "allium", "blue_orchid", "oxeye_daisy", "cornflower", "lily_of_the_valley", "red_tulip",
            "orange_tulip", "white_tulip", "pink_tulip", "sunflower", "lilac", "rose_bush", "peony", "brown_mushroom", "red_mushroom"}) {
            source(same, same.equals("sand") || same.equals("gravel") ? 2 : 5, same);
        }
    }

    static {
        for (String meat : new String[] {"beef", "porkchop", "mutton", "chicken", "rabbit"}) source(meat, 500); // yerdan topilmaydi, lekin sumkada bo'lsa pishirsa bo'ladi
    }

    private static void source(String item, double cost, String... blocks) {
        Set<Block> set = new HashSet<>();
        for (String b : blocks) set.add(BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(b)));
        SOURCES.put(item, new Source(set, cost));
    }

    private Quartermaster() {
    }

    /** Bitta sayohat: bitta buyumdan kerakli miqdor. */
    static final class Trip {
        final Item item;
        final int amount;
        private final Box keepOut;
        private final List<SupplyPlan.Step> steps;
        private final Survivor.State s = new Survivor.State(Survival.Goal.AUTO);
        private int at, ticks, atStart = -1;
        private long since = -1;
        /** Oxirgi marta kerakli blok ko'ringan payt. */
        private long seen = -1, farAt;

        /** Shu ish uchun cho'kich kerak-u, sumkada yaroqlisi qolmagan (yo'lda singan). */
        boolean disarmed(Bot m) {
            if (at >= steps.size() || steps.get(at).kind() != SupplyPlan.Kind.GATHER) return false;
            String w = steps.get(at).item();
            int need = switch (w) {
                case "diamond", "raw_gold", "redstone", "emerald" -> 3;
                case "raw_iron", "raw_copper", "lapis_lazuli" -> 2;
                case "obsidian" -> 4;
                default -> LEVEL.containsKey(w) ? 1 : 0;
            };
            for (int i = 0; i < 36 && need > 0; i++) if (Survivor.tierOf(Survivor.path(m.getInventory().getItem(i).getItem()), "pickaxe") >= Math.min(need, 3)) need = 0;
            return need > 0;
        }

        /** Hammasi sumkada bor: hech narsa izlash shart emas. */
        boolean fromBag() {
            return steps.stream().noneMatch(s -> s.kind() == SupplyPlan.Kind.GATHER);
        }

        String debug() {
            return at + "/" + steps.size() + " target=" + (s.target == null ? "-" : s.target.toShortString().replace(",", " ")) + " dig=" + s.dig + " stand="
                + (s.stand == null ? "-" : s.stand.toShortString().replace(",", " ")) + " bad=" + s.bad.size() + " need=" + s.need + " progress=" + s.progress;
        }

        private Trip(Item item, int amount, Box keepOut, List<SupplyPlan.Step> steps) {
            this.item = item;
            this.amount = amount;
            this.keepOut = keepOut;
            this.steps = steps;
        }
    }

    // ---- reja ----

    private static String name(Item i) {
        return BuiltInRegistries.ITEM.getKey(i).getPath();
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name));
    }

    /** O'yindagi retseptlardan bir marta tuziladi (server almashsa yangidan). */
    private static SupplyPlan plan(ServerLevel lv) {
        Object rm = lv.getServer().getRecipeManager();
        if (plan != null && planOf == rm) return plan;
        List<SupplyPlan.Recipe> all = new ArrayList<>();
        for (RecipeHolder<?> h : lv.getServer().getRecipeManager().getRecipes()) {
            try {
                List<Ingredient> in;
                ItemStack out;
                boolean smelt = h.value().getType() == RecipeType.SMELTING;
                if (h.value() instanceof ShapedRecipe || h.value() instanceof ShapelessRecipe) {
                    CraftingRecipe c = (CraftingRecipe) h.value();
                    in = new ArrayList<>();
                    var info = c.placementInfo();
                    for (int k : info.slotsToIngredientIndex()) if (k >= 0) in.add(info.ingredients().get(k));
                    out = c.assemble(CraftingInput.EMPTY, lv.registryAccess());
                } else if (smelt && h.value() instanceof AbstractCookingRecipe c) {
                    in = List.of(c.input());
                    out = c.assemble(new SingleRecipeInput(ItemStack.EMPTY), lv.registryAccess());
                } else {
                    continue;
                }
                if (out.isEmpty() || in.isEmpty() || !out.getComponentsPatch().isEmpty()) continue;
                List<List<String>> slots = new ArrayList<>();
                for (Ingredient g : in) slots.add(g.items().map(x -> name(x.value())).toList());
                all.add(new SupplyPlan.Recipe(name(out.getItem()), out.getCount(), slots, smelt));
            } catch (RuntimeException e) {
                // boshqa modning g'alati retsepti: usiz ham ishlaymiz
            }
        }
        Map<String, Double> find = new HashMap<>();
        SOURCES.forEach((k, v) -> find.put(k, v.cost));
        plan = new SupplyPlan(all, find);
        planOf = rm;
        recipes = all;
        BY_WOOD.clear();
        return plan;
    }

    /** Eman emas, qayin yoki archa o'rmonida ham yog'och izlab uzoqqa ketmaslik uchun: atrofda bor daraxt bo'yicha reja. */
    private static SupplyPlan plan(Unit u, ServerLevel lv, Bot m) {
        SupplyPlan usual = plan(lv);
        Map<String, Integer> own = new HashMap<>(); // sumkasida yog'ochi bo'lsa, boshqa turini izlab yurmaydi
        for (int i = 0; i < 36; i++) {
            String n = name(m.getInventory().getItem(i).getItem());
            if (Survivor.isLog(n) && SOURCES.containsKey(n)) own.merge(n, m.getInventory().getItem(i).getCount(), Integer::sum);
        }
        String most = own.entrySet().stream().filter(e -> e.getValue() >= 3).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        if (most != null) return byWood(most);
        Predicate<BlockState> wild = st -> Survivor.isLog(Survivor.path(st.getBlock())) && !Survivor.path(st.getBlock()).startsWith("stripped");
        BlockPos log = u.sight.find(lv, m, Sight.FAR, wild, p -> Survivor.natural(lv, p) ? 0 : Double.POSITIVE_INFINITY);
        if (log == null) log = u.sight.recall(lv, m.blockPosition(), wild, p -> lv.hasChunkAt(p) && Survivor.natural(lv, p), 200);
        if (log == null) return usual;
        String wood = Survivor.path(lv.getBlockState(log).getBlock());
        if (!SOURCES.containsKey(wood)) return usual;
        return byWood(wood);
    }

    private static SupplyPlan byWood(String wood) {
        return BY_WOOD.computeIfAbsent(wood, w -> {
            Map<String, Double> find = new HashMap<>();
            SOURCES.forEach((k, v) -> find.put(k, k.equals(w) ? 3 : v.cost));
            return new SupplyPlan(recipes, find);
        });
    }

    static boolean canFind(ServerLevel lv, Item item) {
        return plan(lv).possible(name(item));
    }

    /**
     * Shu ishchiga topshiriq: yetishmaydiganlardan hali hech kim ketmagan birinchisi. {@code need} - buyum va nechta kerakligi.
     * Topib bo'ladigani qolmagan bo'lsa null.
     */
    static Trip assign(Unit u, Bot m, ServerLevel lv, Map<Item, Integer> need, Blueprint around) {
        for (Map.Entry<Item, Integer> e : need.entrySet()) {
            if (e.getValue() <= 0 || CLAIMED.containsKey(e.getKey()) || !canFind(lv, e.getKey())) continue;
            int n = Math.min(MAX_TRIP, e.getValue());
            Map<String, Integer> stock = new HashMap<>();
            for (int i = 0; i < 36; i++) {
                ItemStack st = m.getInventory().getItem(i);
                if (!st.isEmpty() && !st.isDamageableItem()) stock.merge(name(st.getItem()), st.getCount(), Integer::sum);
            }
            for (Item other : need.keySet()) if (other != e.getKey()) stock.remove(name(other)); // bino uchun kerakli narsa xomashyoga ketmasin
            List<SupplyPlan.Step> steps = plan(u, lv, m).plan(name(e.getKey()), n, stock, ArmyHub.now() > u.noCoalUntil);
            if (steps == null) continue;
            Box b = around.box;
            Trip t = new Trip(e.getKey(), n, new Box(b.x1() - 3, b.y1() - 3, b.z1() - 3, b.x2() + 3, b.y2() + 3, b.z2() + 3), steps);
            CLAIMED.put(e.getKey(), t);
            return t;
        }
        return null;
    }

    /** Bitta buyum, bino bilan bog'liq emas (o'zini jihozlash uchun). */
    static Trip fetch(Unit u, Bot m, ServerLevel lv, Item item, int n) {
        Map<String, Integer> stock = new HashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack st = m.getInventory().getItem(i);
            if (!st.isEmpty() && !st.isDamageableItem()) stock.merge(name(st.getItem()), st.getCount(), Integer::sum);
        }
        String want = name(item);
        SupplyPlan by = plan(u, lv, m);
        if (want.equals("oak_log")) want = by.cheapestLog();
        List<SupplyPlan.Step> steps = by.plan(want, n, stock, ArmyHub.now() > u.noCoalUntil);
        return steps == null ? null : new Trip(item, n, new Box(0, -999, 0, 0, -999, 0), steps);
    }

    static void release(Trip t) {
        if (t != null) CLAIMED.remove(t.item, t);
    }

    static void releaseAll() {
        CLAIMED.clear();
        plan = null;
        planOf = null;
    }

    // ---- bajarish ----

    static Result tick(Unit u, Bot m, ServerLevel lv, Trip t, long now) {
        if (t.since < 0) t.since = t.seen = now;
        if (t.at >= t.steps.size()) return Result.DONE;
        SupplyPlan.Step st = t.steps.get(t.at);
        boolean deep = LEVEL.containsKey(st.item()); // yer ostidan izlash uzoq davom etadi
        if (now - t.since > (deep ? 2 * DEEP : GIVE_UP) || now - t.seen > (deep ? DEEP : BLIND)) return Result.IMPOSSIBLE;
        if (st.item().equals("coal") && st.kind() == SupplyPlan.Kind.GATHER && !t.item.equals(net.minecraft.world.item.Items.COAL) && now - t.seen > 1000) {
            u.noCoalUntil = now + 12000;
            return Result.RETRY;
        }
        u.sight.look(lv, m, 20, Sight.FAR, now);
        Item it = item(st.item());
        if (st.kind() != SupplyPlan.Kind.GATHER || t.s.target != null) t.seen = now;
        switch (st.kind()) {
            case GATHER -> {
                if (t.atStart < 0) t.atStart = m.getInventory().countItem(it);
                int got = m.getInventory().countItem(it) - t.atStart;
                if (got >= st.amount()) {
                    next(t);
                } else {
                    find(u, m, lv, t, st.item(), SOURCES.get(st.item()), now);
                    u.label = "Qidirmoqda: " + st.item() + " " + got + "/" + st.amount();
                }
            }
            case CRAFT -> {
                u.label = "Yasamoqda: " + st.item();
                m.getNavigation().stop();
                if (++t.ticks % 5 == 1) m.swing(InteractionHand.MAIN_HAND);
                if (t.ticks >= 10 && !convert(m, lv, st, it)) return Result.IMPOSSIBLE;
                if (t.ticks >= 10) next(t);
            }
            case SMELT -> {
                // sakkizta o'choq yonma-yon: har biri o'yin tezligida, 10 soniyada bitta
                m.getNavigation().stop();
                u.label = "Eritmoqda: " + st.item() + " " + Math.min(st.amount(), t.ticks / TICKS_PER_SMELT) + "/" + st.amount();
                if (++t.ticks >= st.amount() * TICKS_PER_SMELT) {
                    if (!convert(m, lv, st, it)) return Result.IMPOSSIBLE;
                    next(t);
                }
            }
        }
        return Result.WORKING;
    }

    private static void next(Trip t) {
        t.at++;
        t.ticks = 0;
        t.atStart = -1;
        t.s.target = null;
    }

    private static boolean convert(Bot m, ServerLevel lv, SupplyPlan.Step st, Item out) {
        for (Map.Entry<String, Integer> e : st.uses().entrySet()) if (m.getInventory().countItem(item(e.getKey())) < e.getValue()) return false;
        for (Map.Entry<String, Integer> e : st.uses().entrySet()) Survivor.removeItem(m, item(e.getKey()), e.getValue());
        for (int left = st.amount(); left > 0; ) {
            int k = Math.min(left, out.getDefaultMaxStackSize());
            Survivor.give(m, lv, new ItemStack(out, k));
            left -= k;
        }
        return true;
    }

    /** Ko'rinib turgan (yoki ilgari ko'rgan) eng yaqin blokka borib, uni kovlaydi; hech narsa ko'rinmasa izlashga tushadi. */
    private static void find(Unit u, Bot m, ServerLevel lv, Trip t, String what, Source src, long now) {
        Survivor.State s = t.s;
        if (s.target != null && !src.blocks.contains(lv.getBlockState(s.target).getBlock())) s.target = null;
        if (s.target == null && now >= s.scanAt) {
            s.target = nearest(u, lv, m, t, src, LEVEL.containsKey(what), now);
            s.stand = null;
            s.dig = false;
            s.approach = 0;
            s.digSince = now;
            s.scanAt = now + (s.target == null ? 10 : 0);
            u.stuck.reset();
            if (s.target != null) u.scout.reset();
        }
        // toshsiz g'orda na ko'prik, na boshpana quriladi: kamaysa, avval yonidagi devordan oladi
        if (LEVEL.containsKey(what) && LEVEL.get(what) != TOP && Survivor.buried(lv, m) && Runner.quarry(u, m, lv, u.run, now, 10, 40, "Tosh g'amlamoqda")) return;
        if (s.target == null) {
            if (Survivor.peek(u, s, m, lv, now)) return;
            Integer level = LEVEL.get(what);
            if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD) u.scout.wander(u, m, lv, 48, p -> Math.sqrt(p.distSqr(m.blockPosition())), now);
            else if (level == null) Survivor.explore(u, s, m, lv, now);
            else if (level == TOP || !glean(u, m, lv, now)) u.scout.prospect(u, m, lv, level == TOP ? (int) Pilot.surfaceY(lv, m.getX(), m.getZ(), m.getY()) - 9 : level, now);
            return;
        }
        BlockPos p = s.target;
        int r;
        boolean soft = lv.getBlockState(p).getDestroySpeed(lv, p) <= 0.4f || Survivor.isLog(name(lv.getBlockState(p).getBlock().asItem()));
        if (Delver.reach(m, p) && !p.equals(Delver.feet(m).below())) {
            boolean ore = name(lv.getBlockState(p).getBlock().asItem()).endsWith("_ore");
            r = Survivor.mine(u, s, m, lv, p, now, true);
            if (r == Survivor.DONE) {
                s.target = null;
                if (ore) Survivor.dug(s, p, now);
            }
        } else if (Survivor.buried(lv, m) || (!soft && (Math.abs(p.getY() - m.getY()) > 12 || m.distanceToSqr(p.getX(), p.getY(), p.getZ()) < 48 * 48))) { // tosh va ruda: g'or, kovlash va ko'prik bilan
            r = u.delver.go(u, m, lv, p, 2, now) != Delver.WORKING || now - s.digSince > 3600 ? Survivor.FAIL : Survivor.WORKING;
        } else if (!s.dig) {
            if (s.stand == null) s.stand = reach(lv, m, p);
            r = Survivor.approach(u, s, m, lv, p, now);
            if (r == Survivor.FAIL && lv.getBlockState(p).getDestroySpeed(lv, p) > 0.4f) { // daraxt va gullarga tunnel ochilmaydi
                s.dig = true;
                s.digSince = now;
                u.stuck.reset();
                return;
            }
        } else {
            r = now - s.digSince > 1200 ? Survivor.FAIL : Survivor.tunnel(u, s, m, lv, p, now);
        }
        if (r == Survivor.FAIL) {
            s.bad.add(p.asLong());
            s.target = null;
        }
    }

    /** Blokka qo'l yetadigan eng yaqin turish joyi; daraxtning yuqori qismi uchun to'rt blok pastdan ham. */
    private static BlockPos reach(ServerLevel lv, Bot m, BlockPos p) {
        BlockPos best = null;
        for (BlockPos f : BlockPos.betweenClosed(p.offset(-3, -4, -3), p.offset(3, 1, 3))) {
            double dx = f.getX() - p.getX(), dz = f.getZ() - p.getZ(), dy = f.getY() + 1.62 - p.getY() - 0.5;
            if ((dx == 0 && dz == 0) || dx * dx + dz * dz + dy * dy > 3.8 * 3.8 || !lv.hasChunkAt(f) || !Worker.standable(lv, f)) continue;
            if (best == null || f.distToCenterSqr(m.position()) < best.distToCenterSqr(m.position())) best = f.immutable();
        }
        return best;
    }

    private static final Map<Block, Integer> ORE_TIER = Map.of(net.minecraft.world.level.block.Blocks.COAL_ORE, 1, net.minecraft.world.level.block.Blocks.DEEPSLATE_COAL_ORE, 1,
        net.minecraft.world.level.block.Blocks.IRON_ORE, 2, net.minecraft.world.level.block.Blocks.DEEPSLATE_IRON_ORE, 2,
        net.minecraft.world.level.block.Blocks.DIAMOND_ORE, 3, net.minecraft.world.level.block.Blocks.DEEPSLATE_DIAMOND_ORE, 3);

    /** Yer ostida yo'l-yo'lakay ko'ringan kerakli rudani ham oladi (o'yinchi ham yonidan o'tib ketmaydi). True - hozir shu bilan band. */
    static boolean glean(Unit u, Bot m, ServerLevel lv, long now) {
        if (u.spare != null && (now > u.spareUntil || !ORE_TIER.containsKey(lv.getBlockState(u.spare).getBlock()))) {
            if (now > u.spareUntil) { // yetib bo'lmadi: bir muddat yo'lidan qolmaydi
                u.wander.bad.add(u.spare.asLong());
                u.gleanAt = now + 400;
            }
            u.spare = null;
        }
        if (u.spare == null) {
            if (now % 10 != 0) return Survivor.peek(u, u.wander, m, lv, now);
            if (now < u.gleanAt || m.getInventory().getFreeSlot() < 0) return false;
            int pick = 0;
            for (int i = 0; i < 36; i++) pick = Math.max(pick, Survivor.tierOf(Survivor.path(m.getInventory().getItem(i).getItem()), "pickaxe"));
            int tier = pick, coal = count(m, "coal"), iron = count(m, "raw_iron") + count(m, "iron_ingot");
            u.spare = u.sight.find(lv, m, 8, st -> {
                Integer t = ORE_TIER.get(st.getBlock());
                return t != null && t <= tier && (t == 1 ? coal < 24 : t == 3 || iron < 40);
            }, q -> u.wander.bad.contains(q.asLong()) || Survivor.lavaNear(lv, q) || soaked(lv, q) || Math.abs(q.getY() - m.getY()) > 5 ? Double.POSITIVE_INFINITY : 0);
            if (u.spare == null) return false;
            u.spareUntil = now + 300;
        }
        u.label = "Yo'lda ruda olmoqda";
        BlockPos under = Delver.feet(m).below();
        if (u.spare.equals(under) && Delver.open(lv, under.below())) {
            u.spareUntil = 0; // ostida bo'shliq: ustida turib kovlanmaydi
        } else if (Delver.reach(m, u.spare)) {
            int r = Survivor.mine(u, u.wander, m, lv, u.spare, now, true);
            if (r == Survivor.DONE) Survivor.dug(u.wander, u.spare, now);
            if (r == Survivor.FAIL) u.spareUntil = 0;
        } else if (u.delver.go(u, m, lv, u.spare, 2, now) != Delver.WORKING && !Delver.reach(m, u.spare)) {
            u.spareUntil = 0;
        }
        return true;
    }

    private static int count(Bot m, String item) {
        return m.getInventory().countItem(item(item));
    }

    /** Avval yaqin atrofga sinchiklab, ba'zan uzoqqa ham qaraydi; ko'rinmasa ilgari ko'rganini eslaydi. */
    private static BlockPos nearest(Unit u, ServerLevel lv, Bot m, Trip t, Source src, boolean deep, long now) {
        Predicate<BlockState> want = st -> src.blocks.contains(st.getBlock());
        java.util.function.ToDoubleFunction<BlockPos> cost = p -> {
            if (t.s.bad.contains(p.asLong()) || t.keepOut.contains(p.getX(), p.getY(), p.getZ())) return Double.POSITIVE_INFINITY;
            if (Survivor.isLog(Survivor.path(lv.getBlockState(p).getBlock())) && !Survivor.natural(lv, p)) return Double.POSITIVE_INFINITY;
            if (deep && soaked(lv, p)) return Double.POSITIVE_INFINITY; // suv ostida kovlab, nafasi yetmay qoladi
            return Survivor.lavaNear(lv, p) ? 900 : 0;
        };
        boolean far = now >= t.farAt;
        if (far) t.farAt = now + 100;
        BlockPos p = u.sight.find(lv, m, far ? Sight.FAR : 24, want, cost);
        return p != null ? p : u.sight.recall(lv, m.blockPosition(), want, q -> !lv.hasChunkAt(q) || cost.applyAsDouble(q) < 900, 120);
    }

    /** Tepasi yoki yoni suv. */
    private static boolean soaked(ServerLevel lv, BlockPos p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) if (d != net.minecraft.core.Direction.DOWN && lv.getFluidState(p.relative(d)).is(net.minecraft.tags.FluidTags.WATER)) return true;
        return false;
    }
}
