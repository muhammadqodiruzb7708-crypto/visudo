package dev.visudo.client.army;

import dev.visudo.core.Pathfinder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Tabiiy dunyoda istalgan nuqtaga yetib borish: g'orlardan yuradi, toshni kovlaydi, jar va lava ustiga blok qo'yib o'tadi.
 * Yo'l A* bilan topiladi, bunda kovlash va blok qo'yish vaqti ham hisobga olinadi. Qidiruv bo'lib-bo'lib bajariladi.
 * Faqat tabiiy bloklar kovlanadi; {@link #wild} yoqilsa (qal'a, stronghold) sandiq va shunga o'xshashlardan boshqa hammasi.
 */
final class Delver {
    static final int WORKING = 0, DONE = 1, FAIL = 2;
    /** Bir qidiruvda ko'riladigan eng ko'p katak va bir bosqich uzunligi. */
    private static final int NODES = 7000, HOP = 28, SLICE = 150;
    private static final Pathfinder.Options MOVES = new Pathfinder.Options(3, true, true);
    /** Nether, End va dunyo tubidagi g'orlar: pastda lava yoki bo'shliq, sakrab tushish yo'q. */
    private static final Pathfinder.Options CAREFUL = new Pathfinder.Options(1, true, true, false);
    private static final Set<Block> NATURAL = new HashSet<>();
    /** Yo'l qurishga ishlatiladigan bloklar, avval keraksizrog'i. */
    static final List<Item> FILLER = List.of(Items.NETHERRACK, Items.COBBLED_DEEPSLATE, Items.DIRT, Items.COBBLESTONE, Items.TUFF, Items.ANDESITE, Items.DIORITE,
        Items.GRANITE, Items.BLACKSTONE, Items.BASALT, Items.END_STONE, Items.NETHER_BRICKS, Items.STONE, Items.SANDSTONE, Items.RED_SANDSTONE, Items.DRIPSTONE_BLOCK, Items.SOUL_SOIL, Items.SOUL_SAND);

    static {
        for (String n : new String[] {"tuff", "calcite", "dripstone_block", "sandstone", "red_sandstone", "obsidian", "end_stone", "netherrack", "basalt", "smooth_basalt",
            "blackstone", "magma_block", "glowstone", "nether_wart_block", "warped_wart_block", "shroomlight", "crimson_stem", "warped_stem", "crimson_hyphae",
            "warped_hyphae", "crimson_nylium", "warped_nylium", "moss_block", "sculk", "cobweb", "ice", "packed_ice", "blue_ice", "amethyst_block", "budding_amethyst",
            "gilded_blackstone", "infested_stone", "infested_deepslate", "raw_iron_block", "raw_copper_block", "bone_block", "pumpkin", "melon", "bamboo",
            "mangrove_roots", "muddy_mangrove_roots", "brown_mushroom_block", "red_mushroom_block", "mushroom_stem", "pale_moss_block", "resin_block"}) {
            NATURAL.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(n)));
        }
        NATURAL.remove(Blocks.AIR);
    }

    private final Sight sight;
    private final Set<Long> banned = new HashSet<>();
    private final Survivor.State dig = new Survivor.State(dev.visudo.army.Survival.Goal.AUTO);
    private BlockPos goal;
    private int near;
    boolean wild;
    private Pathfinder.Search search;
    private List<Pathfinder.Node> path = List.of();
    private int idx, fails;
    private long placeAt, nanos;
    private long nodeSince, lastTick;
    private int nodeIdx = -1;
    private String why = "";

    Delver(Sight sight) {
        this.sight = sight;
    }

    String debug() {
        return "goal=" + (goal == null ? "-" : goal.toShortString()) + " near=" + near + " path=" + idx + "/" + path.size() + " seek=" + (search == null ? "-" : search.visited() + "n" + nanos / 1000000 + "ms") + " fails=" + fails + " banned=" + banned.size()
            + " why=" + why + (idx < path.size() ? " next=" + path.get(idx) : "");
    }

    /** Boshqa ish (jang, ov) botni joyidan qo'zg'atadi: yo'l qaytadan tuziladi. */
    void pause() {
        path = List.of();
        search = null;
    }

    void reset() {
        goal = null;
        search = null;
        path = List.of();
        fails = 0;
        banned.clear();
    }

    /**
     * {@code to} ga (yoki undan {@code near} blok ichiga) bir tick yaqinlashadi. DONE - yetdi, FAIL - bir necha yo'l sinab ko'rildi,
     * yetib bo'lmaydi.
     */
    int go(Unit u, Bot m, ServerLevel lv, BlockPos to, int near, long now) {
        if (goal == null || goal.distManhattan(to) > 2 || near != this.near) {
            reset();
            goal = to.immutable();
            this.near = near;
        }
        BlockPos f = feet(m);
        if (reached(f)) {
            m.getNavigation().stop();
            path = List.of();
            search = null;
            return DONE;
        }
        m.getNavigation().stop();
        sight.look(lv, m, 20, lv.dimension() == net.minecraft.world.level.Level.OVERWORLD ? Sight.FAR : 128, now);
        if (idx >= path.size()) {
            if (search == null) begin(m, lv, f);
            return seek(lv) ? WORKING : fail();
        }
        return walk(u, m, lv, f, now);
    }

    /** Qo'l yetadimi (o'yinchining 4.5 blokli masofasi). */
    static boolean reach(Bot m, BlockPos p) {
        return m.getEyePosition().distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) < 4.7 * 4.7;
    }

    static BlockPos feet(Bot m) {
        return BlockPos.containing(m.getX(), m.getY() + 0.05, m.getZ());
    }

    private boolean reached(BlockPos f) {
        return Math.abs(f.getX() - goal.getX()) <= near && Math.abs(f.getZ() - goal.getZ()) <= near && Math.abs(f.getY() - goal.getY()) <= near;
    }

    private int fail() {
        if (++fails < 4) return WORKING;
        fails = 0;
        banned.clear();
        return FAIL;
    }

    // ---- yo'l qidirish ----

    private void begin(Bot m, ServerLevel lv, BlockPos f) {
        double dx = goal.getX() - f.getX(), dy = goal.getY() - f.getY(), dz = goal.getZ() - f.getZ(), d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        BlockPos g = d <= HOP ? goal : f.offset((int) Math.round(dx / d * HOP), (int) Math.round(dy / d * HOP), (int) Math.round(dz / d * HOP));
        nanos = 0;
        search = new Pathfinder.Search(new Rock(lv, m, sight, wild, banned, blocks(m) > 0), new Pathfinder.Node(f.getX(), f.getY(), f.getZ()), g.getX(), g.getY(), g.getZ(), NODES, lv.dimension() == net.minecraft.world.level.Level.OVERWORLD && f.getY() > -40 ? MOVES : CAREFUL, 4, d <= HOP ? near : 1);
    }

    /** Qidiruvni umumiy vaqt chegarasi ichida davom ettiradi. False - natija yaroqsiz. */
    private boolean seek(ServerLevel lv) {
        while (Nav.solvent(lv)) {
            long t0 = System.nanoTime();
            boolean over = search.step(SLICE);
            nanos += System.nanoTime() - t0;
            Nav.charge(System.nanoTime() - t0);
            if (!over) continue;
            path = search.result().path();
            boolean whole = search.result().complete();
            search = null;
            idx = 1;
            nodeIdx = -1;
            if (path.size() < 2) {
                why = "yo'l yo'q";
                path = List.of();
                return false;
            }
            // to'liq bo'lmagan yo'lning oxiri ishonchsiz: uchdan ikkisigacha borib, qayta qidiriladi
            if (!whole && path.size() > 6) path = path.subList(0, path.size() * 2 / 3);
            return true;
        }
        return true;
    }

    // ---- yurish ----

    private int walk(Unit u, Bot m, ServerLevel lv, BlockPos f, long now) {
        Pathfinder.Node n = path.get(idx), a = path.get(idx - 1);
        double cx = n.x() + 0.5, cz = n.z() + 0.5, dh = Math.hypot(cx - m.getX(), cz - m.getZ());
        if (dh < 0.35 && Math.abs(m.getY() - n.y()) < 0.8) {
            idx++;
            fails = 0;
            return WORKING;
        }
        if (nodeIdx != idx || now - lastTick > 3) { // yeb yoki jang qilib turgan vaqti hisobga olinmaydi
            nodeIdx = idx;
            nodeSince = now;
        }
        lastTick = now;
        if (Math.abs(f.getX() - a.x()) + Math.abs(f.getZ() - a.z()) > 3 || m.getY() < Math.min(a.y(), n.y()) - 1.5 || m.getY() > Math.max(a.y(), n.y()) + 2.5) {
            why = "surildi " + n;
            path = List.of(); // surilib ketdi yoki yiqildi
            return WORKING;
        }
        // 1) tana o'tadigan kataklar bo'shatiladi
        int top = Math.max(n.y(), a.y()) + 1;
        for (int y = top; y >= n.y(); y--) {
            int r = clear(u, m, lv, new BlockPos(n.x(), y, n.z()), now);
            if (r != DONE) return r == FAIL ? skip(n, "tana") : dug(now);
        }
        if (n.y() > a.y()) {
            int r = clear(u, m, lv, new BlockPos(a.x(), a.y() + 2, a.z()), now);
            if (r != DONE) return r == FAIL ? skip(n, "bosh") : dug(now);
        }
        // 2) yon va tepadan lava oqib kirmasligi uchun teshiklar yopiladi
        for (int y = n.y(); y <= top; y++) {
            BlockPos c = new BlockPos(n.x(), y, n.z());
            if (lv.getFluidState(c).is(FluidTags.LAVA)) { // oqib kirib bo'ldi: yopib, boshqa yo'l izlaydi
                if (now < placeAt) return dug(now);
                fill(m, lv, c, now);
                return skip(n, "lava ichida");
            }
        }
        for (int y = n.y(); y <= top; y++) {
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN) continue;
                BlockPos s = new BlockPos(n.x(), y, n.z()).relative(d);
                if (s.getX() == a.x() && s.getZ() == a.z()) continue;
                // yon tomondan suv ham bosib kelmasin: suv to'lgan yo'lakda bot nafas ololmaydi
                if (y <= n.y() + 1 && !lv.getFluidState(new BlockPos(n.x(), y, n.z())).is(FluidTags.WATER) && lv.getFluidState(s).is(FluidTags.WATER) && lv.getFluidState(s).isSource() && blocks(m) > 0
                    && now >= placeAt && fill(m, lv, s, now)) return dug(now);
                if (lv.getFluidState(s).is(FluidTags.LAVA) && (now < placeAt || !fill(m, lv, s, now))) return blocks(m) > 0 ? dug(now) : skip(n, "lava");
            }
        }
        // 3) oyoq ostiga
        BlockPos floor = new BlockPos(n.x(), n.y() - 1, n.z());
        boolean swim = lv.getFluidState(floor.above()).is(FluidTags.WATER);
        if (!swim && open(lv, floor) && !lv.getBlockState(floor.above()).is(BlockTags.CLIMBABLE)) {
            if (now < placeAt) return dug(now);
            if (!fill(m, lv, floor, now)) return skip(n, "pol");
            return dug(now);
        }
        Gate.open(m, lv, n.x(), n.y(), n.z());
        if (idx + 1 < path.size()) Gate.open(m, lv, path.get(idx + 1).x(), path.get(idx + 1).y(), path.get(idx + 1).z());
        u.label = u.label.isEmpty() ? "Yo'lda" : u.label;
        boolean edge = ledge(lv, n) || ledge(lv, a);
        m.getMoveControl().setWantedPosition(cx, n.y(), cz, edge && n.y() < a.y() ? 0.35 : 1.0);
        m.sure = true;
        if (n.y() == a.y() && edge) m.creep = true;
        else m.dash = straight(lv);
        if (Math.abs(n.x() - a.x()) + Math.abs(n.z() - a.z()) == 2 && (n.x() == a.x() || n.z() == a.z()) && Math.hypot(a.x() + 0.5 - m.getX(), a.z() + 0.5 - m.getZ()) > 0.35) m.hop = true;
        if (now - nodeSince > 60) return skip(n, "yurmadi");
        return WORKING;
    }

    /** Tor ko'prik: yonida jar yoki lava bor, egilib yurilmasa yiqilib tushiladi. */
    private static boolean ledge(ServerLevel lv, Pathfinder.Node n) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = new BlockPos(n.x(), n.y() - 1, n.z()).relative(d);
            if (!open(lv, p)) continue;
            int deep = 0;
            while (deep < 4 && open(lv, p.below(deep)) && !lv.getFluidState(p.below(deep)).is(FluidTags.LAVA)) deep++;
            if (deep >= 4 || lv.getFluidState(p.below(deep)).is(FluidTags.LAVA)) return true;
        }
        return false;
    }

    /** Oldinda uch qadam ochiq va tekis: yugursa bo'ladi. */
    private boolean straight(ServerLevel lv) {
        for (int i = idx; i < idx + 3; i++) {
            if (i >= path.size()) return false;
            Pathfinder.Node n = path.get(i), a = path.get(i - 1);
            BlockPos p = new BlockPos(n.x(), n.y(), n.z());
            if (n.y() != a.y() || !open(lv, p) || !open(lv, p.above()) || open(lv, p.below()) || ledge(lv, n)) return false;
        }
        return true;
    }

    private int dug(long now) {
        nodeSince = now;
        return WORKING;
    }

    private int skip(Pathfinder.Node n, String reason) {
        why = reason + " " + n;
        banned.add(BlockPos.asLong(n.x(), n.y(), n.z()));
        path = List.of();
        return fail();
    }

    static boolean open(ServerLevel lv, BlockPos p) {
        BlockState st = lv.getBlockState(p);
        return st.getCollisionShape(lv, p).isEmpty();
    }

    private int clear(Unit u, Bot m, ServerLevel lv, BlockPos p, long now) {
        BlockState st = lv.getBlockState(p);
        VoxelShape sh = st.getCollisionShape(lv, p);
        if (st.is(BlockTags.CLIMBABLE) || Gate.opens(lv, p, st)) return DONE;
        if (sh.isEmpty() && !st.is(Blocks.COBWEB) && !st.is(Blocks.FIRE) && !st.is(Blocks.SOUL_FIRE)) return DONE;
        if (!sh.isEmpty() && sh.max(Direction.Axis.Y) <= 0.2) return DONE; // gilam, yupqa qor
        if (st.getDestroySpeed(lv, p) < 0 || st.hasBlockEntity() || !wild && !natural(st) && !m.own.contains(p.asLong())) return FAIL; // birovning binosi
        int r = Survivor.mine(u, dig, m, lv, p, now, reach(m, p));
        if (r == Survivor.DONE) tidy(m);
        return r == Survivor.FAIL || r == Survivor.NEAR ? FAIL : WORKING;
    }

    /** Sumka keraksiz tosh bilan to'lib qolmasin: uch xona bo'sh turadi, yo'l uchun ko'pi bilan olti to'p blok qoladi. */
    static void tidy(Bot m) {
        int free = 0, brick = 0;
        for (int i = 0; i < 36; i++) if (m.getInventory().getItem(i).isEmpty()) free++;
        if (free >= 3) return;
        for (int i = 0; i < 36 && free < 3; i++) {
            ItemStack s = m.getInventory().getItem(i);
            boolean stone = FILLER.contains(s.getItem()) && ++brick > 6;
            boolean trash = stone || junk(s) || s.is(Items.ROTTEN_FLESH) && Care.pantry(m) >= 12;
            if (!trash) continue;
            m.drop(s.copy(), false, false);
            m.getInventory().setItem(i, ItemStack.EMPTY);
            free++;
        }
    }

    /** Yig'ishga ham, olib yurishga ham arzimaydigan narsa. */
    static boolean junk(ItemStack s) {
        return s.is(Items.GRAVEL) || s.is(Items.SAND) || s.is(Items.RED_SAND) || s.is(Items.CALCITE) || s.is(Items.CLAY_BALL) || s.is(Items.RAW_COPPER)
                || s.is(Items.REDSTONE) || s.is(Items.LAPIS_LAZULI) || s.is(Items.QUARTZ) || s.is(Items.GOLD_NUGGET) || s.is(Items.GLOWSTONE_DUST) || s.is(Items.BONE) || s.is(Items.GUNPOWDER)
                || s.is(Items.CRIMSON_ROOTS) || s.is(Items.WARPED_ROOTS) || s.is(Items.POINTED_DRIPSTONE) || s.is(Items.WHEAT_SEEDS) || s.is(Items.SPIDER_EYE);
    }

    // ---- blok qo'yish ----

    static int blocks(Bot m) {
        int n = 0;
        for (Item i : FILLER) n += m.getInventory().countItem(i);
        return n;
    }

    private boolean fill(Bot m, ServerLevel lv, BlockPos p, long now) {
        if (now < placeAt) return false;
        if (!put(m, lv, p)) return false;
        placeAt = now + 4;
        return true;
    }

    /** Sumkadagi tosh yoki tuproqdan bittasini shu katakka qo'yadi. */
    static boolean put(Bot m, ServerLevel lv, BlockPos p) {
        BlockState there = lv.getBlockState(p);
        if (!there.canBeReplaced() || !Worker.inReach(m, p) && m.distanceToSqr(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5) > 25) return false;
        boolean end = lv.dimension() == net.minecraft.world.level.Level.END && m.getInventory().countItem(Items.END_STONE) > 0; // ajdaho uni buzolmaydi
        for (Item i : FILLER) {
            if (m.getInventory().countItem(i) == 0 || end && i != Items.END_STONE) continue;
            if (lv.dimension() != net.minecraft.world.level.Level.OVERWORLD && (i == Items.COBBLESTONE || i == Items.BLACKSTONE) && m.getInventory().countItem(i) <= 9) continue; // cho'kich sinsa kerak bo'ladi
            if (!lv.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, new net.minecraft.world.phys.AABB(p)).isEmpty()) return false;
            m.own.add(p.asLong());
            lv.setBlock(p, ((BlockItem) i).getBlock().defaultBlockState(), 3);
            Survivor.removeItem(m, i, 1);
            m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
            m.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    // ---- dunyo yo'l qidiruvchi ko'zi bilan ----

    static boolean natural(BlockState s) {
        return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(BlockTags.MINEABLE_WITH_SHOVEL) || s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS)
            || s.is(BlockTags.TERRACOTTA) || NATURAL.contains(s.getBlock()) || Survivor.path(s.getBlock()).endsWith("_ore");
    }

    /** Ustiga chiqib bo'lmaydigan blok: turganda yoki sakrab tushganda zarar yetkazadi. */
    static boolean stings(BlockState s) {
        return s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.CACTUS) || s.is(BlockTags.CAMPFIRES);
    }

    /**
     * Yo'lni kovlab va qurib o'tadigan bot uchun dunyo. Bitta qidiruvga bitta nusxa. Bot ko'rmagan joy yaxlit tosh deb olinadi:
     * ichidagi g'or ham, lava ham unga noma'lum.
     */
    static final class Rock implements Pathfinder.Terrain {
        private static final int SOLID = 1, AVOID = 2, FLOOR = 4, WET = 8, DIG = 16, CLIMB = 32, LAVA = 64, HOLE = 128, SEEN = 256, DOOR_X = 512, DOOR_Z = 1024, SLIDE = 2048;
        private static final int COST = 12;
        private final ServerLevel lv;
        private final Bot m;
        private final Sight sight;
        private final int bx, by, bz;
        private final BlockState plain;
        private final boolean wild, build, hell;
        private final Set<Long> banned;
        private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap cache = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap(4096);
        private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap tops = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
        private final Map<Block, Integer> times = new HashMap<>();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final List<ItemStack> tools = new ArrayList<>();

        Rock(ServerLevel lv, Bot m, Sight sight, boolean wild, Set<Long> banned, boolean build) {
            tops.defaultReturnValue(Integer.MIN_VALUE);
            this.lv = lv;
            this.m = m;
            this.sight = lv.dimension() == net.minecraft.world.level.Level.END ? null : sight; // Endda hammasi ochiq
            this.bx = m.getBlockX();
            this.by = m.getBlockY();
            this.bz = m.getBlockZ();
            this.plain = (lv.dimension() == net.minecraft.world.level.Level.NETHER ? Blocks.NETHERRACK : by < 0 ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState();
            this.wild = wild;
            this.banned = banned;
            this.build = build;
            this.hell = lv.dimension() == net.minecraft.world.level.Level.NETHER;
            for (int i = 0; i < 9; i++) if (m.getInventory().getItem(i).isDamageableItem()) tools.add(m.getInventory().getItem(i));
        }

        /** Kovlash vaqti, yurish qadamlarida (bir qadam taxminan 4 tick). */
        private int time(BlockState s) {
            return times.computeIfAbsent(s.getBlock(), b -> {
                float hard = s.getDestroySpeed(lv, pos), best = s.requiresCorrectToolForDrops() ? 1 / 100f : 1 / 30f;
                if (hard < 0) return 9999;
                for (ItemStack t : tools) {
                    boolean ok = !s.requiresCorrectToolForDrops() || t.isCorrectToolForDrops(s);
                    best = Math.max(best, t.getDestroySpeed(s) / (ok ? 30f : 100f));
                }
                return Math.max(1, Math.round(hard / best / 4));
            });
        }

        /** Bot bu joyni hali ko'rmagan. Yonidagini va osmon ostidagini biladi. */
        private boolean hidden(int x, int y, int z) {
            if (sight == null || Math.abs(x - bx) <= 3 && Math.abs(y - by) <= 3 && Math.abs(z - bz) <= 3 || sight.knows(lv, x, y, z)) return false;
            if (hell) return true;
            long col = BlockPos.asLong(x, 0, z);
            int top = tops.get(col);
            if (top == Integer.MIN_VALUE) {
                top = lv.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
                tops.put(col, top);
            }
            return y < top - 1;
        }

        private int look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            int have = cache.get(k); // 0 - hali qaralmagan
            if (have != 0) return have & ~SEEN;
            pos.set(x, y, z);
            int f = 0, cost = 0;
            if (y <= lv.getMinY() || y >= lv.getMinY() + lv.getHeight() - 2 || !lv.hasChunkAt(pos)) {
                f = SOLID;
            } else if (hidden(x, y, z)) {
                boolean bed = hell ? y < 5 || y > 122 : y < lv.getMinY() + 5;
                f = bed || banned.contains(k) ? SOLID : DIG | FLOOR;
                cost = time(plain);
            } else {
                BlockState s = lv.getBlockState(pos);
                VoxelShape sh = s.getCollisionShape(lv, pos);
                int axis = Gate.axis(s);
                if (axis >= 0) f |= axis == 0 ? DOOR_X : DOOR_Z;
                if (s.getBlock() instanceof net.minecraft.world.level.block.FallingBlock) f |= SLIDE;
                double top = sh.isEmpty() ? 0 : sh.max(Direction.Axis.Y);
                boolean lava = s.getFluidState().is(FluidTags.LAVA), climb = s.is(BlockTags.CLIMBABLE);
                boolean harm = s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.NETHER_PORTAL)
                    || s.is(Blocks.END_PORTAL) || s.is(Blocks.POINTED_DRIPSTONE);
                if (lava) f |= LAVA | AVOID;
                if (harm) f |= AVOID;
                if (s.getFluidState().is(FluidTags.WATER)) f |= WET;
                if (climb) f |= CLIMB;
                if (!climb && top > 0.2 && !Gate.opens(lv, pos, s) || s.is(Blocks.COBWEB)) {
                    cost = time(s);
                    if (!s.hasBlockEntity() && cost < 400 && (wild || natural(s) || m.own.contains(k))) f |= DIG;
                    else f |= SOLID;
                }
                if (!climb && top > 0.45 && top <= 1.0001 && !stings(s)) f |= FLOOR;
                if (sh.isEmpty() && s.canBeReplaced()) f |= HOLE;
                if (banned.contains(k)) f |= SOLID;
            }
            int v = f | Math.min(cost, 4000) << COST;
            cache.put(k, v | SEEN);
            return v;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return (look(x, y, z) & SOLID) != 0;
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return (look(x, y, z) & AVOID) != 0;
        }

        @Override
        public boolean floor(int x, int y, int z) {
            int v = look(x, y, z);
            return (v & FLOOR) != 0 || (build && (v & HOLE) != 0);
        }

        @Override
        public boolean wet(int x, int y, int z) {
            return (look(x, y, z) & WET) != 0;
        }

        @Override
        public boolean water(int x, int y, int z) {
            return (look(x, y, z) & WET) != 0;
        }

        @Override
        public boolean climbable(int x, int y, int z) {
            return (look(x, y, z) & CLIMB) != 0;
        }

        @Override
        public boolean diggable(int x, int y, int z) {
            return (look(x, y, z) & DIG) != 0;
        }

        @Override
        public int doorAxis(int x, int y, int z) {
            int v = look(x, y, z);
            return (v & DOOR_X) != 0 ? 0 : (v & DOOR_Z) != 0 ? 1 : -1;
        }

        @Override
        public double extra(int x, int y, int z) {
            int v = look(x, y, z);
            return ((v & DIG) != 0 ? (v >> COST) + (hell ? 2 : 0) : 0) + ((v & WET) != 0 ? 1.2 : 0); // Netherda cho'kich tejaladi: yangisini yasashga yog'och yo'q
        }

        @Override
        public double penalty(int x, int y, int z) {
            double c = 0;
            if ((look(x, y - 1, z) & FLOOR) == 0 && (look(x, y, z) & (WET | CLIMB)) == 0) c += hell ? 5 : 2.5; // blok qo'yish kerak; Netherda ko'prik ustida ghast urib tushiradi
            for (int dy = 0; dy <= 2; dy++) {
                if ((look(x + 1, y + dy, z) & LAVA) != 0) c += 25;
                if ((look(x - 1, y + dy, z) & LAVA) != 0) c += 25;
                if ((look(x, y + dy, z + 1) & LAVA) != 0) c += 25;
                if ((look(x, y + dy, z - 1) & LAVA) != 0) c += 25;
            }
            if ((look(x, y + 2, z) & SLIDE) != 0) c += 25; // qum yoki shag'al boshiga to'kiladi
            if ((look(x, y + 1, z) & WET) != 0) c += 40; // boshi suv ichida qoladi
            if ((look(x, y, z) & WET) == 0 && ((look(x + 1, y, z) | look(x - 1, y, z) | look(x, y, z + 1) | look(x, y, z - 1) | look(x, y + 2, z)) & WET) != 0) c += 6; // suv bosadi
            if ((look(x, y + 2, z) & LAVA) != 0 || (look(x, y + 3, z) & LAVA) != 0) c += 25;
            return c;
        }
    }
}
