package dev.visudo.client.army;

import dev.visudo.army.OrderKind;
import dev.visudo.army.Survival;
import dev.visudo.army.Survival.Act;
import dev.visudo.army.Survival.Kit;
import dev.visudo.army.Survival.Recipe;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * A unit that plays survival: it starts with empty hands, chops trees, crafts a table and tools from what it has, digs
 * stone and iron, smelts it and puts on iron armour, and walks the world when there is nothing left to do. What to do
 * next is decided by {@link Survival} (which has no Minecraft in it); this class does it with the same rules a player
 * has: a block takes the time its tool needs, only comes out with the right tool, and the drops land in the unit's own
 * bag. Crafting and smelting follow the recipes but happen without opening any menu.
 */
final class Survivor {
    private Survivor() {
    }

    /** Everything one survival unit remembers. */
    static final class State {
        Survival.Goal goal = Survival.Goal.AUTO;
        Act act;
        final Kit kit = new Kit();
        long nextKit;
        long nextAdopt;
        BlockPos target;
        BlockPos stand;
        BlockPos digPos;
        boolean dig;
        int progress, need, approach;
        final Set<Long> bad = new HashSet<>();
        long badClear;
        long scanAt;
        BlockPos table, furnace;
        int smeltTicks, fuelBuf;
        boolean lit;
        double ex, ez;
        boolean hasExplore;
        long exploreSince;
        /** Yer ostidan chiqadigan joy. */
        BlockPos up;
        /** Hozirgina olingan ruda o'rni: tomirning davomi bormi, ichiga qaraydi. */
        BlockPos peek;
        long peekUntil;
        final Set<Long> visited = new HashSet<>();
        long nextVisit;
        int exploreFails;
        long digSince;
        // what the web page shows
        String stage = "";
        List<String> milestones = List.of();
        Map<String, Integer> inv = Map.of();
        int crafted;
        int mined;
        final Map<String, Integer> minedBy = new LinkedHashMap<>();

        State(Survival.Goal g) {
            goal = g;
        }
    }

    static final int WORKING = 0, DONE = 1, FAIL = 2, NEAR = 3;
    private static final Map<String, Item> PLANKS = new HashMap<>();

    static {
        PLANKS.put("oak", Items.OAK_PLANKS);
        PLANKS.put("spruce", Items.SPRUCE_PLANKS);
        PLANKS.put("birch", Items.BIRCH_PLANKS);
        PLANKS.put("jungle", Items.JUNGLE_PLANKS);
        PLANKS.put("acacia", Items.ACACIA_PLANKS);
        PLANKS.put("dark_oak", Items.DARK_OAK_PLANKS);
        PLANKS.put("mangrove", Items.MANGROVE_PLANKS);
        PLANKS.put("cherry", Items.CHERRY_PLANKS);
    }

    private static final Set<Block> LOGS = blocksEnding("_log");
    private static final Set<Block> LEAVES = blocksEnding("_leaves");

    private static Set<Block> blocksEnding(String suffix) {
        Set<Block> out = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Block b : BuiltInRegistries.BLOCK) if (path(b).endsWith(suffix)) out.add(b);
        return out;
    }

    // ---- names ----

    static String path(Item i) {
        return BuiltInRegistries.ITEM.getKey(i).getPath();
    }

    static String path(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    static boolean isLog(String p) {
        return p.endsWith("_log");
    }

    static boolean isPlank(String p) {
        return p.endsWith("_planks");
    }

    static boolean isCobble(String p) {
        return p.equals("cobblestone") || p.equals("cobbled_deepslate") || p.equals("blackstone");
    }

    /** The ingredient key ("log", "plank", ...) an item counts as, or null. */
    static String keyOf(ItemStack s) {
        if (s.isEmpty()) return null;
        String p = path(s.getItem());
        if (isLog(p)) return "log";
        if (isPlank(p)) return "plank";
        if (isCobble(p)) return "cobble";
        return switch (p) {
            case "stick" -> "stick";
            case "coal", "charcoal" -> "coal";
            case "raw_iron" -> "raw_iron";
            case "iron_ingot" -> "iron";
            default -> null;
        };
    }

    static int tierOf(String p, String kind) {
        if (!p.endsWith("_" + kind)) return 0;
        if (p.startsWith("wooden_")) return 1;
        if (p.startsWith("stone_")) return 2;
        if (p.startsWith("iron_") || p.startsWith("golden_") || p.startsWith("diamond_") || p.startsWith("netherite_")) return 3;
        return 0;
    }

    // ---- the bag ----

    private static int countKey(Bot m, String key) {
        Inventory inv = m.getInventory();
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (key.equals(keyOf(s))) n += s.getCount();
        }
        return n;
    }

    private static void remove(Bot m, String key, int n) {
        Inventory inv = m.getInventory();
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (!key.equals(keyOf(s))) continue;
            int t = Math.min(n, s.getCount());
            s.shrink(t);
            n -= t;
        }
    }

    private static String firstLogType(Bot m) {
        Inventory inv = m.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if ("log".equals(keyOf(s))) {
                String p = path(s.getItem());
                return p.substring(0, p.length() - 4);
            }
        }
        return "oak";
    }

    static void give(Bot m, ServerLevel lv, ItemStack s) {
        ItemStack rest = s.copy();
        m.getInventory().add(rest);
        if (!rest.isEmpty()) Block.popResource(lv, m.blockPosition(), rest);
    }

    /** What the unit carries and has built, as plain counts for the planner. */
    static Kit readKit(Bot m, State s, ServerLevel lv) {
        Kit k = s.kit;
        k.log = countKey(m, "log");
        k.plank = countKey(m, "plank");
        k.stick = countKey(m, "stick");
        k.cobble = countKey(m, "cobble");
        k.coal = countKey(m, "coal");
        k.rawIron = countKey(m, "raw_iron");
        k.iron = countKey(m, "iron");
        k.food = 0;
        k.pick = 0;
        k.axe = 0;
        k.sword = 0;
        k.tableItems = 0;
        k.furnaceItems = 0;
        Inventory inv = m.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.isEmpty()) continue;
            String p = path(st.getItem());
            k.pick = Math.max(k.pick, tierOf(p, "pickaxe"));
            k.axe = Math.max(k.axe, tierOf(p, "axe"));
            k.sword = Math.max(k.sword, tierOf(p, "sword"));
            if (p.equals("crafting_table")) k.tableItems += st.getCount();
            if (p.equals("furnace")) k.furnaceItems += st.getCount();
        }
        k.helmet = m.getItemBySlot(EquipmentSlot.HEAD).is(Items.IRON_HELMET);
        k.chest = m.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE);
        k.legs = m.getItemBySlot(EquipmentSlot.LEGS).is(Items.IRON_LEGGINGS);
        k.boots = m.getItemBySlot(EquipmentSlot.FEET).is(Items.IRON_BOOTS);
        if (s.table != null && !lv.getBlockState(s.table).is(Blocks.CRAFTING_TABLE)) s.table = null;
        if (s.furnace != null && !lv.getBlockState(s.furnace).is(Blocks.FURNACE)) s.furnace = null;
        k.hasTable = s.table != null;
        k.hasFurnace = s.furnace != null;
        k.tableNear = s.table != null && near(m, s.table, 4.0);
        k.furnaceNear = s.furnace != null && near(m, s.furnace, 4.0);
        return k;
    }

    private static boolean near(Bot m, BlockPos p, double r) {
        double dx = m.getX() - (p.getX() + 0.5), dz = m.getZ() - (p.getZ() + 0.5), dy = m.getEyeY() - (p.getY() + 0.5);
        return dx * dx + dy * dy + dz * dz <= r * r;
    }

    /** Armour tier word for the web page ("iron", "leather", or ""). */
    static String armorTier(Bot m) {
        for (EquipmentSlot sl : new EquipmentSlot[] {EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack st = m.getItemBySlot(sl);
            if (st.isEmpty()) continue;
            String p = path(st.getItem());
            int u = p.indexOf('_');
            return u > 0 ? p.substring(0, u) : p;
        }
        return "";
    }

    /** The unit's bag in a few words for the web page. */
    static Map<String, Integer> invSummary(Bot m) {
        Map<String, Integer> o = new LinkedHashMap<>();
        for (String k : new String[] {"log", "plank", "stick", "cobble", "coal", "raw_iron", "iron"}) o.put(k, countKey(m, k));
        int food = 0;
        Inventory inv = m.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (!st.isEmpty() && st.has(net.minecraft.core.component.DataComponents.FOOD)) food += st.getCount();
        }
        o.put("food", food);
        return o;
    }

    // ---- crafting ----

    private static Item outItem(Bot m, Recipe r) {
        return switch (r.out()) {
            case "plank" -> PLANKS.getOrDefault(firstLogType(m), Items.OAK_PLANKS);
            case "stick" -> Items.STICK;
            case "crafting_table" -> Items.CRAFTING_TABLE;
            case "furnace" -> Items.FURNACE;
            case "wooden_pickaxe" -> Items.WOODEN_PICKAXE;
            case "wooden_axe" -> Items.WOODEN_AXE;
            case "wooden_sword" -> Items.WOODEN_SWORD;
            case "stone_pickaxe" -> Items.STONE_PICKAXE;
            case "stone_axe" -> Items.STONE_AXE;
            case "stone_sword" -> Items.STONE_SWORD;
            case "iron_pickaxe" -> Items.IRON_PICKAXE;
            case "iron_axe" -> Items.IRON_AXE;
            case "iron_sword" -> Items.IRON_SWORD;
            case "iron_helmet" -> Items.IRON_HELMET;
            case "iron_chestplate" -> Items.IRON_CHESTPLATE;
            case "iron_leggings" -> Items.IRON_LEGGINGS;
            case "iron_boots" -> Items.IRON_BOOTS;
            default -> null;
        };
    }

    private static void craft(Unit u, State s, Bot m, ServerLevel lv, Recipe r) {
        Item out = outItem(m, r);
        if (out == null) return;
        for (Map.Entry<String, Integer> e : r.in().entrySet()) {
            if (countKey(m, e.getKey()) < e.getValue()) return;
        }
        // the planks take the wood of the log that is spent
        Item made = out;
        for (Map.Entry<String, Integer> e : r.in().entrySet()) remove(m, e.getKey(), e.getValue());
        ItemStack stack = new ItemStack(made, r.count());
        switch (r.out()) {
            case "iron_helmet" -> m.setItemSlot(EquipmentSlot.HEAD, stack);
            case "iron_chestplate" -> m.setItemSlot(EquipmentSlot.CHEST, stack);
            case "iron_leggings" -> m.setItemSlot(EquipmentSlot.LEGS, stack);
            case "iron_boots" -> m.setItemSlot(EquipmentSlot.FEET, stack);
            default -> give(m, lv, stack);
        }
        s.crafted++;
        m.swing(InteractionHand.MAIN_HAND);
        u.label = "Yasamoqda: " + r.out().replace('_', ' ');
        s.nextKit = 0;
    }

    /** Puts the best tools in the first hotbar slots and selects the one that fits the block. */
    private static void organise(Bot m) {
        Inventory inv = m.getInventory();
        String[] kinds = {"sword", "pickaxe", "axe"};
        for (int slot = 0; slot < kinds.length; slot++) {
            int best = -1, bt = 0;
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack st = inv.getItem(i);
                if (st.isEmpty()) continue;
                int t = tierOf(path(st.getItem()), kinds[slot]);
                if (t > bt) {
                    bt = t;
                    best = i;
                }
            }
            if (best >= 0 && best != slot && slot < 9) {
                ItemStack a = inv.getItem(best), b = inv.getItem(slot);
                inv.setItem(slot, a);
                inv.setItem(best, b);
            }
        }
    }

    private static void hold(Bot m, String kind) {
        int slot = kind.equals("sword") ? 0 : kind.equals("pickaxe") ? 1 : kind.equals("axe") ? 2 : -1;
        if (slot < 0) return;
        ItemStack st = m.getInventory().getItem(slot);
        if (!st.isEmpty() && tierOf(path(st.getItem()), kind) > 0) m.getInventory().setSelectedSlot(slot);
        else if (m.getInventory().getSelectedSlot() <= 2) m.getInventory().setSelectedSlot(8);
    }

    private static String toolFor(BlockState st) {
        String p = path(st.getBlock());
        if (isLog(p) || isPlank(p) || p.equals("crafting_table")) return "axe";
        if (p.contains("ore") || p.contains("stone") || p.contains("deepslate") || p.equals("furnace") || p.contains("cobble") || p.contains("andesite")
            || p.contains("diorite") || p.contains("granite")) return "pickaxe";
        return "";
    }

    // ---- the tick ----

    static void tick(Unit u, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        State s = u.surv;
        if (s == null) {
            s = new State(Survival.Goal.AUTO);
            u.surv = s;
        }
        if (now >= s.nextKit) {
            s.nextKit = now + 5;
            readKit(m, s, lv);
            organise(m);
            s.milestones = Survival.milestones(s.kit);
            if (now % 20 < 5) s.inv = invSummary(m);
            adopt(s, m, lv, now);
        }
        if (now >= s.badClear) {
            s.badClear = now + 1200;
            s.bad.clear();
        }
        if (now >= s.nextVisit) {
            s.nextVisit = now + 20;
            s.visited.add(chunkKey(m.getBlockX() >> 4, m.getBlockZ() >> 4));
        }
        if (Care.tick(u, m, lv, now)) {
            s.target = null;
            return;
        }
        Act a = Survival.decide(s.goal, s.kit, u.role.fights());
        if (a != s.act) {
            s.act = a;
            s.stage = Survival.stage(a);
            s.target = null;
            s.stand = null;
            s.dig = false;
            s.progress = 0;
            s.need = 0;
            s.digPos = null;
        }
        switch (a) {
            case WOOD -> gather(u, s, m, lv, now, 0);
            case STONE -> gather(u, s, m, lv, now, 1);
            case IRON -> gather(u, s, m, lv, now, 2);
            case CRAFT -> {
                Recipe r = Survival.nextCraft(s.kit, u.role.fights());
                if (r != null && now % 4 == 0) {
                    craft(u, s, m, lv, r);
                    readKit(m, s, lv);
                }
            }
            case PLACE_TABLE -> place(u, s, m, lv, now, true);
            case PLACE_FURNACE -> place(u, s, m, lv, now, false);
            case GO_TABLE -> goTo(u, s, m, lv, now, s.table, "Stolga bormoqda");
            case GO_FURNACE -> goTo(u, s, m, lv, now, s.furnace, "O'choqqa bormoqda");
            case SMELT -> smelt(u, s, m, lv, now);
            case EXPLORE -> explore(u, s, m, lv, now);
        }
        if (a != Act.SMELT && s.lit) unlight(s, lv);
    }

    private static long chunkKey(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xffffffffL);
    }

    private static long posKey(BlockPos p) {
        return p.asLong();
    }

    /** A table or furnace somebody else put up next to the unit is used too. */
    private static void adopt(State s, Bot m, ServerLevel lv, long now) {
        if (now < s.nextAdopt || (s.table != null && s.furnace != null)) return;
        s.nextAdopt = now + 40;
        BlockPos c = m.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-3, -1, -3), c.offset(3, 2, 3))) {
            if (s.table == null && lv.getBlockState(p).is(Blocks.CRAFTING_TABLE)) s.table = p.immutable();
            if (s.furnace == null && lv.getBlockState(p).is(Blocks.FURNACE)) s.furnace = p.immutable();
        }
    }

    // ---- gathering ----

    private static boolean wanted(int type, BlockState st) {
        if (st.isAir()) return false;
        Block b = st.getBlock();
        return switch (type) {
            case 0 -> LOGS.contains(b);
            case 1 -> b == Blocks.STONE || b == Blocks.DEEPSLATE || b == Blocks.COBBLESTONE;
            default -> b == Blocks.IRON_ORE || b == Blocks.DEEPSLATE_IRON_ORE;
        };
    }

    static boolean unsafe(ServerLevel lv, BlockPos p) {
        if (!lv.getFluidState(p).isEmpty()) return true;
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (!lv.hasChunkAt(n) || !lv.getFluidState(n).isEmpty()) return true;
        }
        return false;
    }

    static boolean lavaNear(ServerLevel lv, BlockPos p) {
        for (Direction d : Direction.values()) if (lv.getFluidState(p.relative(d)).is(net.minecraft.tags.FluidTags.LAVA)) return true;
        return false;
    }

    /** Yer ostida (usti yopiq). */
    static boolean buried(ServerLevel lv, Bot m) {
        return m.getY() < Pilot.surfaceY(lv, m.getX(), m.getZ(), m.getY()) - 4;
    }

    /** A log that belongs to a tree (leaves close by), so houses and signs of the owner are left alone. */
    static boolean natural(ServerLevel lv, BlockPos p) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 0; dy <= 6; dy++) {
                    BlockPos q = p.offset(dx, dy, dz);
                    if (lv.hasChunkAt(q) && LEAVES.contains(lv.getBlockState(q).getBlock())) return true;
                }
            }
        }
        return false;
    }

    static boolean exposed(ServerLevel lv, BlockPos p) {
        for (Direction d : Direction.values()) {
            BlockPos n = p.relative(d);
            if (lv.hasChunkAt(n) && lv.getBlockState(n).getCollisionShape(lv, n).isEmpty()) return true;
        }
        return false;
    }

    /** Atrofidagi olti katakdan nechtasida tosh yo'q. */
    static int exposedSides(ServerLevel lv, BlockPos p) {
        int n = 0;
        for (Direction d : Direction.values()) if (Delver.open(lv, p.relative(d))) n++;
        return n;
    }

    /** Ko'zi bilan ko'rib turgan (temir bo'lsa, ilgari ko'rgan ham) eng yaqin kerakli blok. */
    private static BlockPos findNear(Unit u, ServerLevel lv, Bot m, State s, int type) {
        BlockPos p = u.sight.find(lv, m, type == 1 ? 24 : 48, st -> wanted(type, st), q -> s.bad.contains(posKey(q)) || type == 0 && !natural(lv, q) ? Double.POSITIVE_INFINITY : 0);
        if (p != null || type == 1) return p;
        return u.sight.recall(lv, m.blockPosition(), st -> wanted(type, st), q -> !s.bad.contains(posKey(q)) && (type != 0 || lv.hasChunkAt(q) && natural(lv, q)), 100);
    }

    /** Yuklangan chunklardagi eng yaqin mos blok ({@code ok} dan o'tgan); balandlik farqi ikki hissa hisoblanadi. */
    static BlockPos scan(ServerLevel lv, BlockPos from, int chunks, Predicate<BlockState> want, Predicate<BlockPos> ok) {
        BlockPos best = null;
        double score = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int cx = (from.getX() >> 4) - chunks; cx <= (from.getX() >> 4) + chunks; cx++) {
            for (int cz = (from.getZ() >> 4) - chunks; cz <= (from.getZ() >> 4) + chunks; cz++) {
                LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                LevelChunkSection[] secs = ch.getSections();
                for (int s = 0; s < secs.length; s++) {
                    if (secs[s] == null || secs[s].hasOnlyAir() || !secs[s].maybeHas(want)) continue;
                    int by = (lv.getMinSectionY() + s) << 4;
                    for (int i = 0; i < 4096; i++) {
                        int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                        if (!want.test(secs[s].getBlockState(x, y, z))) continue;
                        p.set((cx << 4) + x, by + y, (cz << 4) + z);
                        double dx = p.getX() - from.getX(), dy = p.getY() - from.getY(), dz = p.getZ() - from.getZ(), d = dx * dx + dz * dz + 2 * dy * dy;
                        if (d >= score || !ok.test(p)) continue;
                        score = d;
                        best = p.immutable();
                    }
                }
            }
        }
        return best;
    }

    private static String gatherText(int type) {
        return type == 0 ? "Yog'och kesmoqda" : type == 1 ? "Tosh qazimoqda" : "Temir qidirmoqda";
    }

    private static void gather(Unit u, State s, Bot m, ServerLevel lv, long now, int type) {
        if (s.target != null) {
            BlockState st = lv.getBlockState(s.target);
            if (!wanted(type, st)) {
                s.target = null;
                s.stand = null;
                s.dig = false;
                s.need = 0;
            }
        }
        if (s.target == null) {
            if (now >= s.scanAt) {
                s.scanAt = now + 20;
                s.target = findNear(u, lv, m, s, type);
            }
            s.dig = false;
            s.stand = null;
            s.approach = 0;
            s.digSince = now;
            if (s.target == null) {
                if (peek(u, s, m, lv, now)) return;
                u.label = type == 0 ? "Daraxt qidirmoqda" : type == 1 ? "Tosh qidirmoqda" : "Temir qidirmoqda";
                if (type == 0) explore(u, s, m, lv, now);
                else u.scout.prospect(u, m, lv, type == 1 ? (int) Pilot.surfaceY(lv, m.getX(), m.getZ(), m.getY()) - 9 : 16, now);
                return;
            }
            u.scout.reset();
            if (type == 2 && unsafe(lv, s.target)) {
                s.bad.add(posKey(s.target));
                s.target = null;
                return;
            }
        }
        BlockPos t = s.target;
        u.label = gatherText(type);
        if (Worker.inReach(m, t)) {
            int r = mine(u, s, m, lv, t, now);
            if (r == DONE) {
                if (type == 2) dug(s, t, now);
                s.mined++;
                s.minedBy.merge(Integer.toString(type), 1, Integer::sum);
                s.target = null;
                s.nextKit = 0;
                s.scanAt = 0;
            } else if (r == FAIL) {
                s.bad.add(posKey(t));
                s.target = null;
            }
            return;
        }
        if (!s.dig) {
            int r = approach(u, s, m, lv, t, now);
            if (r == FAIL) {
                if (type == 0) {
                    s.bad.add(posKey(t));
                    s.target = null;
                } else {
                    s.dig = true;
                    s.digSince = now;
                    u.stuck.reset();
                }
            }
            return;
        }
        int r = tunnel(u, s, m, lv, t, now);
        if (r == FAIL || now - s.digSince > 2400) {
            s.bad.add(posKey(t));
            s.target = null;
            s.dig = false;
        }
    }

    static void dug(State s, BlockPos ore, long now) {
        s.peek = ore;
        s.peekUntil = now + 100;
    }

    /** Ruda olingan chuqurchaga kirib, ichiga qaraydi: tomirning davomi tashqaridan ko'rinmasligi mumkin. True - hozir shu bilan band. */
    static boolean peek(Unit u, State s, Bot m, ServerLevel lv, long now) {
        if (s.peek == null) return false;
        boolean level = Math.abs(s.peek.getY() - Delver.feet(m).getY()) <= 1;
        int r = now > s.peekUntil || unsafe(lv, s.peek) ? Delver.FAIL : u.delver.go(u, m, lv, s.peek, level ? 0 : 1, now);
        if (r == Delver.WORKING) return true;
        s.peek = null;
        s.scanAt = 0;
        if (r == Delver.DONE) u.sight.survey(lv, m, now);
        return r == Delver.DONE;
    }

    static int approach(Unit u, State s, Bot m, ServerLevel lv, BlockPos pos, long now) {
        if (s.stand == null || !Worker.standable(lv, s.stand)) {
            s.stand = Worker.findStand(lv, m, pos, null);
            s.approach = 0;
            if (s.stand == null) return FAIL;
        }
        if (++s.approach > 360) {
            s.stand = null;
            return FAIL;
        }
        double sx = s.stand.getX() + 0.5, sz = s.stand.getZ() + 0.5;
        Pilot.navTo(u, m, lv, sx, s.stand.getY(), sz, now);
        double hd = Math.hypot(sx - m.getX(), sz - m.getZ());
        if (m.getNavigation().isDone() && hd > 0.3 && hd < 3.0 && Math.abs(m.getY() - s.stand.getY()) < 1.5) {
            m.getMoveControl().setWantedPosition(sx, s.stand.getY(), sz, 1.0);
        }
        if (u.stuck.check(now, m.getX(), m.getZ())) {
            u.lastNav = -100;
            if (++u.stuckEvents >= 3) {
                u.stuckEvents = 0;
                s.stand = null;
                return FAIL;
            }
        }
        return WORKING;
    }

    // ---- mining ----

    /** Works on one block from where the unit stands. DONE when it broke, FAIL when it cannot be broken. */
    static int mine(Unit u, State s, Bot m, ServerLevel lv, BlockPos pos, long now) {
        return mine(u, s, m, lv, pos, now, Worker.inReach(m, pos));
    }

    static int mine(Unit u, State s, Bot m, ServerLevel lv, BlockPos pos, long now, boolean reach) {
        BlockState st = lv.getBlockState(pos);
        if (st.isAir()) return DONE;
        if (st.getDestroySpeed(lv, pos) < 0 || st.hasBlockEntity()) return FAIL;
        if (!reach) return NEAR;
        if (!pos.equals(s.digPos)) {
            s.digPos = pos;
            s.need = 0;
            s.progress = 0;
        }
        m.getNavigation().stop();
        m.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (u.order == OrderKind.SURVIVE) hold(m, toolFor(st));
        else Nav.holdBest(m, lv, pos, st); // tayyor jihozli ishchining asboblari istalgan uyada
        if (s.need == 0) {
            float per = st.getDestroyProgress(m, lv, pos);
            s.need = per <= 0 ? 600 : Math.max(1, (int) Math.ceil(1.0f / per));
            s.progress = 0;
        }
        s.progress++;
        if (s.progress % 6 == 1) m.swing(InteractionHand.MAIN_HAND);
        lv.destroyBlockProgress(m.getId(), pos, Math.min(9, s.progress * 10 / s.need));
        if (s.progress < s.need) return WORKING;
        lv.destroyBlockProgress(m.getId(), pos, -1);
        harvest(m, lv, pos, st);
        s.need = 0;
        s.progress = 0;
        s.digPos = null;
        return DONE;
    }

    static void harvest(Bot m, ServerLevel lv, BlockPos pos, BlockState st) {
        boolean right = m.hasCorrectToolForDrops(st);
        ItemStack tool = m.getMainHandItem();
        List<ItemStack> drops = right ? Block.getDrops(st, lv, pos, null, m, tool) : List.of();
        lv.destroyBlock(pos, false, m);
        if (!tool.isEmpty() && tool.isDamageableItem()) tool.hurtAndBreak(1, m, EquipmentSlot.MAINHAND);
        for (ItemStack d : drops) give(m, lv, d);
    }

    // ---- tunnelling ----

    /**
     * Digs one more step of a 1x2 tunnel towards the goal (a staircase when the goal is higher or lower) and walks into
     * it. It stops, and the goal is given up, when a cell it would open touches water or lava or has no floor.
     */
    static int tunnel(Unit u, State s, Bot m, ServerLevel lv, BlockPos goal, long now) {
        BlockPos f = BlockPos.containing(m.getX(), m.getY() + 0.05, m.getZ());
        int dx = goal.getX() - f.getX(), dz = goal.getZ() - f.getZ(), dy = goal.getY() - f.getY();
        int sx = 0, sz = 0;
        if (Math.abs(dx) >= Math.abs(dz)) sx = Integer.signum(dx);
        else sz = Integer.signum(dz);
        if (sx == 0 && sz == 0) sx = 1;
        int ny = dy <= -1 ? -1 : dy >= 2 ? 1 : 0;
        BlockPos n = f.offset(sx, ny, sz);
        List<BlockPos> cells = new ArrayList<>(3);
        cells.add(n);
        cells.add(n.above());
        if (ny == 1) cells.add(f.above(2));
        for (BlockPos c : cells) {
            if (!lv.hasChunkAt(c) || lv.isOutsideBuildHeight(c.getY() - 2)) return FAIL;
            BlockState st = lv.getBlockState(c);
            if (st.getCollisionShape(lv, c).isEmpty() && st.getFluidState().isEmpty()) continue;
            if (unsafe(lv, c)) return FAIL;
            if (st.getDestroySpeed(lv, c) < 0 || st.hasBlockEntity()) return FAIL;
            int r = mine(u, s, m, lv, c, now);
            if (r == FAIL) return FAIL;
            return WORKING;
        }
        BlockPos floor = n.below();
        BlockState fl = lv.getBlockState(floor);
        if (fl.getCollisionShape(lv, floor).isEmpty() || !fl.getFluidState().isEmpty()) return FAIL;
        double wx = n.getX() + 0.5, wz = n.getZ() + 0.5;
        m.getMoveControl().setWantedPosition(wx, n.getY(), wz, 1.0);
        u.label = "Yo'l qazimoqda";
        return WORKING;
    }

    // ---- table and furnace ----

    private static BlockPos freeSpot(ServerLevel lv, Bot m) {
        BlockPos c = m.blockPosition();
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) < 1 && Math.abs(dz) < 1) continue;
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = c.offset(dx, dy, dz);
                    if (!lv.hasChunkAt(p)) continue;
                    BlockState here = lv.getBlockState(p);
                    if (!here.isAir() && !here.canBeReplaced()) continue;
                    BlockPos below = p.below();
                    if (lv.getBlockState(below).getCollisionShape(lv, below).isEmpty() || !lv.getFluidState(p).isEmpty()) continue;
                    if (!lv.getBlockState(p.above()).getCollisionShape(lv, p.above()).isEmpty()) continue;
                    double d = dx * dx + dz * dz + dy * dy * 2.0;
                    if (d < bd) {
                        bd = d;
                        best = p;
                    }
                }
            }
        }
        return best;
    }

    private static void place(Unit u, State s, Bot m, ServerLevel lv, long now, boolean table) {
        u.label = table ? "Ish stolini qo'ymoqda" : "O'choqni qo'ymoqda";
        BlockPos p = freeSpot(lv, m);
        if (p == null) {
            explore(u, s, m, lv, now);
            return;
        }
        m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        Item it = table ? Items.CRAFTING_TABLE : Items.FURNACE;
        if (countItem(m, it) <= 0) return;
        removeItem(m, it, 1);
        lv.setBlock(p, (table ? Blocks.CRAFTING_TABLE : Blocks.FURNACE).defaultBlockState(), 3);
        m.swing(InteractionHand.MAIN_HAND);
        if (table) s.table = p.immutable();
        else s.furnace = p.immutable();
        s.nextKit = 0;
    }

    private static int countItem(Bot m, Item it) {
        return m.getInventory().countItem(it);
    }

    static void removeItem(Bot m, Item it, int n) {
        Inventory inv = m.getInventory();
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack st = inv.getItem(i);
            if (!st.is(it)) continue;
            int t = Math.min(n, st.getCount());
            st.shrink(t);
            n -= t;
        }
    }

    private static void goTo(Unit u, State s, Bot m, ServerLevel lv, long now, BlockPos p, String text) {
        u.label = text;
        if (p == null) return;
        BlockPos stand = Worker.findStand(lv, m, p, null);
        double x = stand != null ? stand.getX() + 0.5 : p.getX() + 0.5, z = stand != null ? stand.getZ() + 0.5 : p.getZ() + 0.5;
        double y = stand != null ? stand.getY() : p.getY();
        Pilot.navTo(u, m, lv, x, y, z, now);
        double hd = Math.hypot(x - m.getX(), z - m.getZ());
        if (m.getNavigation().isDone() && hd > 0.5 && hd < 4.0) m.getMoveControl().setWantedPosition(x, y, z, 1.0);
        if (u.stuck.check(now, m.getX(), m.getZ())) {
            u.lastNav = -100;
            if (++u.stuckEvents >= 4) {
                u.stuckEvents = 0;
                // the table cannot be reached: forget it, a new one is made
                if (p.equals(s.table)) s.table = null;
                if (p.equals(s.furnace)) s.furnace = null;
            }
        }
    }

    // ---- smelting ----

    private static void unlight(State s, ServerLevel lv) {
        s.lit = false;
        if (s.furnace == null) return;
        BlockState st = lv.getBlockState(s.furnace);
        if (st.is(Blocks.FURNACE) && st.hasProperty(BlockStateProperties.LIT)) lv.setBlock(s.furnace, st.setValue(BlockStateProperties.LIT, false), 3);
    }

    /** One raw iron becomes an ingot every 10 seconds (the furnace's own speed), while the unit stays near. Wood or coal is burnt. */
    private static void smelt(Unit u, State s, Bot m, ServerLevel lv, long now) {
        Kit k = s.kit;
        if (s.furnace == null || k.rawIron <= 0) return;
        m.getNavigation().stop();
        m.getLookControl().setLookAt(s.furnace.getX() + 0.5, s.furnace.getY() + 0.5, s.furnace.getZ() + 0.5);
        if (s.fuelBuf <= 0) {
            String f = Survival.fuelToUse(k);
            if (f == null) return;
            remove(m, f, 1);
            s.fuelBuf = Survival.fuelValue(f);
            s.nextKit = 0;
        }
        if (!s.lit) {
            BlockState st = lv.getBlockState(s.furnace);
            if (st.is(Blocks.FURNACE) && st.hasProperty(BlockStateProperties.LIT)) lv.setBlock(s.furnace, st.setValue(BlockStateProperties.LIT, true), 3);
            s.lit = true;
        }
        u.label = "Temir eritmoqda (" + (s.smeltTicks / 20) + "/10 s)";
        if (++s.smeltTicks >= 200) {
            s.smeltTicks = 0;
            s.fuelBuf--;
            remove(m, "raw_iron", 1);
            give(m, lv, new ItemStack(Items.IRON_INGOT));
            s.nextKit = 0;
        }
    }

    // ---- exploring ----

    static void explore(Unit u, State s, Bot m, ServerLevel lv, long now) {
        if (!u.label.startsWith("Daraxt") && !u.label.startsWith("Tosh") && !u.label.startsWith("Temir")) u.label = "Dunyoni kezmoqda";
        double surf = Pilot.surfaceY(lv, m.getX(), m.getZ(), m.getY());
        if ((s.up != null || m.getY() < surf - 8) && s.hasExplore) { // boshlagan bo'lsa, yuzaga chiqquncha
            // far underground: dig up and out first
            if (s.up == null || Math.abs(s.up.getX() - m.getBlockX()) + Math.abs(s.up.getZ() - m.getBlockZ()) > 40) {
                BlockPos at = m.blockPosition().offset(8, 0, 0);
                s.up = at.atY((int) Pilot.surfaceY(lv, at.getX(), at.getZ(), surf));
            }
            if (u.delver.go(u, m, lv, s.up, 2, now) == Delver.WORKING) return;
            s.up = null;
        }
        if (!s.hasExplore || now - s.exploreSince > 900 || Pilot.arrived(m, s.ex, Pilot.surfaceY(lv, s.ex, s.ez, m.getY()), s.ez, 3.0)) pickExplore(s, m, lv, now);
        double ty = Pilot.surfaceY(lv, s.ex, s.ez, m.getY());
        Pilot.navTo(u, m, lv, s.ex, ty, s.ez, now);
        if (u.stuck.check(now, m.getX(), m.getZ())) {
            u.lastNav = -100;
            if (m.getY() < surf - 2) s.up = BlockPos.containing(m.getX() + 6, surf, m.getZ()); // chuqurda qolgan: kovlab chiqadi
            if (++s.exploreFails >= 3) {
                s.exploreFails = 0;
                pickExplore(s, m, lv, now);
            }
        }
    }

    private static void pickExplore(State s, Bot m, ServerLevel lv, long now) {
        double base = ((now * 2654435761L) % 360) * Math.PI / 180.0;
        double bestScore = Double.MAX_VALUE;
        for (int k = 0; k < 8; k++) {
            double ang = base + k * Math.PI / 4.0;
            double dist = 44 + ((now / 7 + k * 13) % 20);
            double x = m.getX() + Math.cos(ang) * dist, z = m.getZ() + Math.sin(ang) * dist;
            int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
            int seen = 0;
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) if (s.visited.contains(chunkKey(cx + dx, cz + dz))) seen++;
            for (double f = 0.3; f <= 1; f += 0.35) { // dengiz tomonga emas
                int wx = (int) Math.floor(m.getX() + (x - m.getX()) * f), wz = (int) Math.floor(m.getZ() + (z - m.getZ()) * f);
                BlockPos w = new BlockPos(wx, 64, wz);
                if (lv.hasChunkAt(w) && !lv.getFluidState(w.atY(lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, wx, wz) - 1)).isEmpty()) seen += 3;
            }
            if (seen < bestScore) {
                bestScore = seen;
                s.ex = x;
                s.ez = z;
            }
        }
        s.hasExplore = true;
        s.exploreSince = now;
    }
}
