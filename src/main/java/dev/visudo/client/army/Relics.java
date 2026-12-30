package dev.visudo.client.army;

import dev.visudo.core.SeedCracker;
import dev.visudo.core.SeedCracker.Clue;
import dev.visudo.core.SeedCracker.Kind;
import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.structures.DesertPyramidPiece;
import net.minecraft.world.level.levelgen.structure.structures.JungleTemplePiece;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;
import net.minecraft.world.level.levelgen.structure.structures.SwampHutPiece;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Inshootlarni ko'rinishidan taniydi. Bot kemaning o'n-o'n besh taxtasini ko'rsa bas: ular qaysi kemaning qaysi joyi ekani
 * o'yindagi shakllar bilan solishtiriladi. Har bir inshoot chunk burchagidan boshlanadi, shuning uchun mos kelgan shakl uning chunkini
 * ham, burilishini ham aytadi. Faqat botlar ko'zi bilan ko'rgan bloklar ishlatiladi.
 */
final class Relics {
    /** Bloklar guruhlari: yog'och turi yoki toshning mo'rligi farqlanmaydi. {@code WEAK} dan yuqorisi tabiatda ham uchraydi. */
    static final byte NONE = 0, PLANKS = 1, LOG = 2, WOOD_STAIRS = 3, WOOD_SLAB = 4, WOOD_FENCE = 5, TRAPDOOR = 6, WOOD_DOOR = 7, CHEST = 8, BRICK = 10,
        OBSIDIAN = 14, GOLD = 15, BARS = 17, CUT_SAND = 20, SAND_STAIRS = 21, SAND_SLAB = 22, ORANGE = 24, BLUE = 25, SNOW = 30, COBBLE = 33, COBBLE_STAIRS = 34, NETHER_BRICK = 40, NETHER_FENCE = 41, NETHER_STAIRS = 42,
        BELL = 50, WEAK = 100, RACK = 101, SANDSTONE = 102, POLISHED = 103, ANY = 104;
    private static final byte[] CAT = new byte[BuiltInRegistries.BLOCK.size() + 64];

    static {
        for (Block b : BuiltInRegistries.BLOCK) {
            int id = BuiltInRegistries.BLOCK.getId(b);
            if (id < CAT.length) CAT[id] = category(BuiltInRegistries.BLOCK.getKey(b).getPath());
        }
    }

    private static byte category(String p) {
        boolean wood = p.matches("(stripped_)?(oak|spruce|birch|jungle|acacia|dark_oak)_.*");
        if (wood) {
            if (p.endsWith("_planks")) return PLANKS;
            if (p.startsWith("stripped_")) return LOG; // po'stlog'i bori tabiatda ham ko'p
            if (p.endsWith("_log") || p.endsWith("_wood")) return NONE;
            if (p.endsWith("_stairs")) return WOOD_STAIRS;
            if (p.endsWith("_slab")) return WOOD_SLAB;
            if (p.endsWith("_fence")) return WOOD_FENCE;
            if (p.endsWith("_trapdoor")) return TRAPDOOR;
            if (p.endsWith("_door")) return WOOD_DOOR;
            return NONE;
        }
        return switch (p) {
            case "chest", "trapped_chest" -> CHEST;
            case "stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", "chiseled_stone_bricks", "polished_blackstone_bricks", "cracked_polished_blackstone_bricks", "chiseled_polished_blackstone" -> BRICK;
            // eskirgan devorda g'isht o'rnida zina yoki plita qolgan bo'ladi: hammasi bitta guruh
            case "stone_brick_stairs", "mossy_stone_brick_stairs", "polished_blackstone_brick_stairs", "stone_brick_slab", "mossy_stone_brick_slab", "polished_blackstone_brick_slab",
                "stone_brick_wall", "mossy_stone_brick_wall", "polished_blackstone_brick_wall" -> BRICK;
            case "obsidian", "crying_obsidian" -> OBSIDIAN;
            case "gold_block" -> GOLD;
            case "iron_bars", "iron_chain" -> BARS;
            case "cut_sandstone", "chiseled_sandstone", "smooth_sandstone" -> CUT_SAND;
            case "sandstone_stairs", "smooth_sandstone_stairs" -> SAND_STAIRS;
            case "sandstone_slab", "smooth_sandstone_slab", "cut_sandstone_slab" -> SAND_SLAB;
            case "orange_terracotta" -> ORANGE;
            case "blue_terracotta" -> BLUE;
            case "snow_block" -> SNOW;
            case "cobblestone", "mossy_cobblestone" -> COBBLE;
            case "cobblestone_stairs" -> COBBLE_STAIRS;
            case "nether_bricks" -> NETHER_BRICK;
            case "nether_brick_fence" -> NETHER_FENCE;
            case "nether_brick_stairs" -> NETHER_STAIRS;
            case "bell" -> BELL;
            case "netherrack", "magma_block" -> RACK;
            case "sandstone" -> SANDSTONE;
            case "polished_granite", "polished_diorite", "polished_andesite" -> POLISHED;
            default -> NONE;
        };
    }

    static byte cat(BlockState s) {
        int id = BuiltInRegistries.BLOCK.getId(s.getBlock());
        return id < CAT.length ? CAT[id] : NONE;
    }

    /** Bitta shakl: chunk burchagiga nisbatan kataklari va u sid haqida aytadigan tasodifiy sonlar. */
    private record Shape(Kind kind, String name, Long2ByteOpenHashMap cells, Map<Byte, long[]> byCat, int[] box, int[][] ways) {
    }

    /** Topilgan inshoot: turi, chunki, necha blok mos kelgani va nechtasi zid. */
    record Match(Clue clue, String name, int hits, int misses) {
    }

    private static final String[] WRECK_BEACHED = {"with_mast", "sideways_full", "sideways_fronthalf", "sideways_backhalf", "rightsideup_full", "rightsideup_fronthalf", "rightsideup_backhalf",
        "with_mast_degraded", "rightsideup_full_degraded", "rightsideup_fronthalf_degraded", "rightsideup_backhalf_degraded"};
    private static final String[] WRECK_OCEAN = {"with_mast", "upsidedown_full", "upsidedown_fronthalf", "upsidedown_backhalf", "sideways_full", "sideways_fronthalf", "sideways_backhalf",
        "rightsideup_full", "rightsideup_fronthalf", "rightsideup_backhalf", "with_mast_degraded", "upsidedown_full_degraded", "upsidedown_fronthalf_degraded", "upsidedown_backhalf_degraded",
        "sideways_full_degraded", "sideways_fronthalf_degraded", "sideways_backhalf_degraded", "rightsideup_full_degraded", "rightsideup_fronthalf_degraded", "rightsideup_backhalf_degraded"};
    private static final String[] CENTERS = {"plains/town_centers/plains_fountain_01", "plains/town_centers/plains_meeting_point_1", "plains/town_centers/plains_meeting_point_2", "plains/town_centers/plains_meeting_point_3",
        "desert/town_centers/desert_meeting_point_1", "desert/town_centers/desert_meeting_point_2", "desert/town_centers/desert_meeting_point_3",
        "savanna/town_centers/savanna_meeting_point_1", "savanna/town_centers/savanna_meeting_point_2", "savanna/town_centers/savanna_meeting_point_3", "savanna/town_centers/savanna_meeting_point_4",
        "snowy/town_centers/snowy_meeting_point_1", "snowy/town_centers/snowy_meeting_point_2", "snowy/town_centers/snowy_meeting_point_3",
        "taiga/town_centers/taiga_meeting_point_1", "taiga/town_centers/taiga_meeting_point_2"};

    /** Qishloq markazi qur'asi (template_pool/village/&lt;tur&gt;/town_centers): jami, odatiy [dan, gacha], zombi [dan, gacha]. */
    private static final int[][] DRAW = {{204, 0, 49, 200, 200}, {204, 50, 99, 201, 201}, {204, 100, 149, 202, 202}, {204, 150, 199, 203, 203},
        {250, 0, 97, 245, 246}, {250, 98, 195, 247, 248}, {250, 196, 244, 249, 249},
        {459, 0, 99, 450, 451}, {459, 100, 149, 452, 452}, {459, 150, 299, 453, 455}, {459, 300, 449, 456, 458},
        {306, 0, 99, 300, 301}, {306, 100, 149, 302, 302}, {306, 150, 299, 303, 305},
        {100, 0, 48, 98, 98}, {100, 49, 97, 99, 99}};

    private final List<Shape> world = new ArrayList<>(), nether = new ArrayList<>();

    /** Shakllar o'yin fayllaridan bir marta o'qiladi; server oqimida chaqiriladi. */
    Relics(ServerLevel lv) {
        var files = lv.getServer().getStructureManager();
        for (Rotation r : Rotation.values()) {
            int[] turn = {SeedCracker.INT, 4, r.ordinal(), r.ordinal()};
            for (String n : WRECK_OCEAN) {
                List<int[]> ways = new ArrayList<>();
                int a = Arrays.asList(WRECK_OCEAN).indexOf(n), b = Arrays.asList(WRECK_BEACHED).indexOf(n);
                ways.add(join(turn, SeedCracker.INT, 20, a, a));
                if (b >= 0) ways.add(join(turn, SeedCracker.INT, 11, b, b));
                add(world, Kind.SHIPWRECK, files.get(Identifier.withDefaultNamespace("shipwreck/" + n)).orElse(null), n, r, Mirror.NONE, new BlockPos(4, 0, 15), ways);
            }
            for (int i = 1; i <= 8; i++) {
                int[] small = join(turn, SeedCracker.FLOAT, 300, 0, SeedCracker.INT, 8, i - 1, i - 1);
                add(world, Kind.OCEAN_RUIN, files.get(Identifier.withDefaultNamespace("underwater_ruin/warm_" + i)).orElse(null), "warm_" + i, r, Mirror.NONE, BlockPos.ZERO, List.of(small));
                cold(files, "", i, r, small);
            }
            int[] warm = {4, 5, 6, 7}, cold = {1, 2, 3, 8};
            for (int i = 0; i < 4; i++) {
                int[] big = join(turn, SeedCracker.FLOAT, 300, 1, SeedCracker.INT, 4, i, i);
                add(world, Kind.OCEAN_RUIN, files.get(Identifier.withDefaultNamespace("underwater_ruin/big_warm_" + warm[i])).orElse(null), "big_warm_" + warm[i], r, Mirror.NONE, BlockPos.ZERO, List.of(big));
                cold(files, "big_", cold[i], r, big);
            }
            for (int i = 0; i < 13; i++) {
                boolean giant = i >= 10;
                String n = giant ? "giant_portal_" + (i - 9) : "portal_" + (i + 1);
                StructureTemplate t = files.get(Identifier.withDefaultNamespace("ruined_portal/" + n)).orElse(null);
                if (t == null) continue;
                BlockPos pivot = new BlockPos(t.getSize().getX() / 2, 0, t.getSize().getZ() / 2);
                for (Mirror mir : new Mirror[] {Mirror.NONE, Mirror.FRONT_BACK}) {
                    int k = giant ? i - 10 : i, of = giant ? 3 : 10;
                    List<int[]> ways = new ArrayList<>();
                    // portal qayerga (yer ustiga, ostiga) tushishini tanlagan sonlar oldin sarflanadi: nechta ekani biomga bog'liq
                    for (int skip = 0; skip < 3; skip++) ways.add(new int[] {SeedCracker.SKIP, skip, SeedCracker.FLOAT, 50, giant ? 1 : 0, SeedCracker.INT, of, k, k, SeedCracker.INT, 4, r.ordinal(), r.ordinal(), SeedCracker.FLOAT, 500, mir == Mirror.NONE ? 1 : 0});
                    add(world, Kind.RUINED_PORTAL, t, n, r, mir, pivot, ways);
                    add(nether, Kind.NETHER_PORTAL, t, n, r, mir, pivot, ways);
                }
            }
            add(world, Kind.IGLOO, files.get(Identifier.withDefaultNamespace("igloo/top")).orElse(null), "igloo", r, Mirror.NONE, new BlockPos(3, 5, 5), List.of(turn));
            for (int i = 0; i < CENTERS.length; i++) {
                String n = CENTERS[i];
                int[] c = DRAW[i];
                List<int[]> ways = List.of(join(turn, SeedCracker.INT, c[0], c[1], c[2]), join(turn, SeedCracker.INT, c[0], c[3], c[4])); // odatiy yoki zombi qishloq
                add(world, Kind.VILLAGE, files.get(Identifier.withDefaultNamespace("village/" + n)).orElse(null), n.substring(n.lastIndexOf('/') + 1), r, Mirror.NONE, BlockPos.ZERO, ways);
            }
        }
        pieces(lv);
    }

    /** Sovuq okean xarobasi uch qatlamdan yig'iladi: butun, yorilgan va yo'sinli g'ishtlar bir joyga ustma-ust qo'yiladi. */
    private void cold(net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager files, String size, int i, Rotation r, int[] way) {
        Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();
        for (String n : new String[] {"brick_", "cracked_", "mossy_"}) files.get(Identifier.withDefaultNamespace("underwater_ruin/" + size + n + i)).ifPresent(t -> read(t, Kind.OCEAN_RUIN, r, Mirror.NONE, BlockPos.ZERO, cells));
        put(world, Kind.OCEAN_RUIN, size + "brick_" + i + " " + r.getSerializedName(), cells, List.of(way));
    }

    private static int[] join(int[] a, int... b) {
        int[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static void add(List<Shape> to, Kind kind, StructureTemplate t, String name, Rotation r, Mirror mir, BlockPos pivot, List<int[]> ways) {
        if (t == null) return;
        Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();
        read(t, kind, r, mir, pivot, cells);
        put(to, kind, name + " " + r.getSerializedName() + (mir == Mirror.NONE ? "" : " mirror"), cells, ways);
    }

    private static void read(StructureTemplate t, Kind kind, Rotation r, Mirror mir, BlockPos pivot, Long2ByteOpenHashMap cells) {
        CompoundTag tag = t.save(new CompoundTag());
        ListTag pal = tag.contains("palette") ? tag.getListOrEmpty("palette") : tag.getListOrEmpty("palettes").getListOrEmpty(0), blocks = tag.getListOrEmpty("blocks");
        byte[] cats = new byte[pal.size()];
        for (int i = 0; i < cats.length; i++) {
            String id = pal.getCompoundOrEmpty(i).getStringOr("Name", "minecraft:air");
            cats[i] = category(id.substring(id.indexOf(':') + 1));
            if ((kind == Kind.RUINED_PORTAL || kind == Kind.NETHER_PORTAL) && cats[i] == NONE && id.contains("stone")) cats[i] = ANY; // eskirganda g'ishtga aylanadi
        }
        for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompoundOrEmpty(i);
            byte c = cats[b.getIntOr("state", 0)];
            if (c == NONE) continue;
            ListTag p = b.getListOrEmpty("pos");
            cells.put(StructureTemplate.transform(new BlockPos(p.getIntOr(0, 0), p.getIntOr(1, 0), p.getIntOr(2, 0)), mir, r, pivot).asLong(), c);
        }
    }

    private static void put(List<Shape> to, Kind kind, String name, Long2ByteOpenHashMap cells, List<int[]> ways) {
        if (cells.size() < 8) return;
        Map<Byte, List<Long>> by = new HashMap<>();
        int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (Long2ByteMap.Entry e : cells.long2ByteEntrySet()) {
            long p = e.getLongKey();
            by.computeIfAbsent(e.getByteValue(), k -> new ArrayList<>()).add(p);
            int[] q = {BlockPos.getX(p), BlockPos.getY(p), BlockPos.getZ(p)};
            for (int i = 0; i < 3; i++) {
                box[i] = Math.min(box[i], q[i]);
                box[i + 3] = Math.max(box[i + 3], q[i]);
            }
        }
        Map<Byte, long[]> byCat = new HashMap<>();
        by.forEach((k, v) -> byCat.put(k, v.stream().mapToLong(Long::longValue).toArray()));
        to.add(new Shape(kind, name, cells, byCat, box, ways.toArray(new int[0][])));
    }

    // ---- kod bilan quriladigan inshootlar ----

    /** Piramida, ibodatxona, jodugar uyi va qal'a boshi faylda emas, kodda: ular xayoliy bo'sh maydonga bir marta qurib ko'riladi. */
    private void pieces(ServerLevel lv) {
        Direction[] around = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        for (int d = 0; d < 4; d++) {
            int[] turn = {SeedCracker.INT, 4, d, d};
            piece(lv, Kind.DESERT_PYRAMID, "pyramid " + around[d], around[d], r -> new DesertPyramidPiece(r, 0, 0), world, turn);
            piece(lv, Kind.JUNGLE_TEMPLE, "temple " + around[d], around[d], r -> new JungleTemplePiece(r, 0, 0), world, turn);
            piece(lv, Kind.SWAMP_HUT, "hut " + around[d], around[d], r -> new SwampHutPiece(r, 0, 0), world, turn);
        }
        piece(lv, Kind.FORTRESS, "crossing", null, r -> new NetherFortressPieces.StartPiece(r, 2, 2), nether, new int[] {SeedCracker.INT, 5, 0, 1});
    }

    private interface Maker {
        StructurePiece make(RandomSource r);
    }

    private static void piece(ServerLevel lv, Kind kind, String name, Direction way, Maker maker, List<Shape> to, int[] roll) {
        StructurePiece p = null;
        for (long s = 0; s < 400 && p == null; s++) {
            StructurePiece q = maker.make(RandomSource.create(s * 0x9E3779B97F4A7C15L)); // yonma-yon sidlarning birinchi soni bir xil bo'ladi
            if (way == null || q.getOrientation() == way) p = q;
        }
        if (p == null) return;
        BoundingBox box = p.getBoundingBox();
        Map<BlockPos, BlockState> stage = new HashMap<>();
        ProtoChunk chunk = new ProtoChunk(new ChunkPos(0, 0), UpgradeData.EMPTY, lv, PalettedContainerFactory.create(lv.registryAccess()), null);
        InvocationHandler h = (self, m, args) -> switch (m.getName()) {
            case "setBlock" -> {
                stage.put(((BlockPos) args[0]).immutable(), (BlockState) args[1]);
                yield true;
            }
            case "getBlockState" -> stage.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState());
            case "getFluidState" -> net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();
            case "getHeightmapPos" -> new BlockPos(((BlockPos) args[1]).getX(), 64, ((BlockPos) args[1]).getZ());
            case "getHeight" -> args == null ? lv.getHeight() : args.length == 3 && args[0] instanceof Heightmap.Types ? 64 : lv.getHeight();
            case "getMinY" -> lv.getMinY();
            case "getSeaLevel" -> 63;
            case "getRandom" -> RandomSource.create(0);
            case "getChunk" -> chunk;
            case "isEmptyBlock" -> stage.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState()).isAir();
            case "destroyBlock", "removeBlock" -> stage.remove((BlockPos) args[0]) != null;
            case "hashCode" -> System.identityHashCode(self);
            case "equals" -> self == args[0];
            default -> m.isDefault() ? InvocationHandler.invokeDefault(self, m, args) : m.getReturnType() == boolean.class ? false : m.getReturnType() == int.class ? 0 : m.getReturnType() == long.class ? 0L : null;
        };
        WorldGenLevel fake = (WorldGenLevel) Proxy.newProxyInstance(WorldGenLevel.class.getClassLoader(), new Class<?>[] {WorldGenLevel.class}, h);
        try {
            p.postProcess(fake, null, null, RandomSource.create(1), new BoundingBox(-64, lv.getMinY(), -64, 64, 200, 64), new ChunkPos(0, 0), new BlockPos(box.minX(), box.minY(), box.minZ()));
        } catch (RuntimeException e) {
            // bloklar qo'yilib bo'lgach jodugar yoki mushuk chaqirilganda to'xtaydi: shakl tayyor
        }
        int floor = stage.keySet().stream().filter(q -> box.isInside(q.getX(), box.minY() + 1, q.getZ())).mapToInt(BlockPos::getY).filter(y -> y >= 40).min().orElse(0);
        Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();
        stage.forEach((q, st) -> {
            byte c = cat(st);
            if (c != NONE && q.getY() >= floor) cells.put(BlockPos.asLong(q.getX(), q.getY() - floor, q.getZ()), c);
        });
        put(to, kind, name, cells, List.of(roll));
    }

    int count() {
        return world.size() + nether.size();
    }

    // ---- solishtirish ----

    /**
     * Ko'rilgan bloklarga eng mos inshoot; ishonch yetarli bo'lmasa null. {@code seen} - joy va uning guruhi (faqat ko'z bilan
     * ko'rilganlari).
     */
    Match match(Long2ByteOpenHashMap seen, boolean hell) {
        List<long[]> anchors = anchors(seen);
        if (anchors.isEmpty()) return null;
        long[] all = seen.keySet().toLongArray();
        record Found(Shape shape, int cx, int cz, int hits, int misses) {
            double score() {
                return hits - 2.0 * misses;
            }
        }
        List<Found> found = new ArrayList<>();
        for (Shape s : hell ? nether : world) {
            Set<Long> tried = new HashSet<>();
            int pad = s.kind == Kind.SHIPWRECK ? 3 : 0; // kemaning yonida boshqa qurilish bo'lmaydi: bo'lsa, bu qishloq uyi yoki ko'prik
            for (long[] a : anchors) {
                long[] same = s.byCat.get((byte) a[1]);
                if (same == null) continue;
                int ax = BlockPos.getX(a[0]), ay = BlockPos.getY(a[0]), az = BlockPos.getZ(a[0]);
                for (long c : same) {
                    int bx = ax - BlockPos.getX(c), bz = az - BlockPos.getZ(c);
                    if ((bx & 15) != 0 || (bz & 15) != 0) continue;
                    int by = ay - BlockPos.getY(c);
                    if (!s.kind.allows(bx >> 4, bz >> 4) || !tried.add(BlockPos.asLong(bx, by, bz))) continue;
                    int hits = 0, misses = 0;
                    for (long p : all) {
                        int x = BlockPos.getX(p) - bx, y = BlockPos.getY(p) - by, z = BlockPos.getZ(p) - bz;
                        byte got = seen.get(p);
                        if (x < s.box[0] || y < s.box[1] || z < s.box[2] || x > s.box[3] || y > s.box[4] || z > s.box[5]) {
                            if (pad > 0 && got < WEAK && x >= s.box[0] - pad && y >= s.box[1] - pad && z >= s.box[2] - pad && x <= s.box[3] + pad && y <= s.box[4] + pad && z <= s.box[5] + pad) misses++;
                            continue;
                        }
                        byte want = s.cells.get(BlockPos.asLong(x, y, z));
                        if (want == got) hits += got < WEAK ? 1 : 0;
                        else if (got < WEAK && want < WEAK) misses++;
                    }
                    if (hits >= 8 && misses * 4 <= hits) found.add(new Found(s, bx >> 4, bz >> 4, hits, misses));
                }
            }
        }
        found.sort((a, b) -> Double.compare(b.score(), a.score()));
        if (found.isEmpty()) return null;
        Found best = found.getFirst();
        List<int[]> ways = new ArrayList<>();
        for (Found f : found) {
            if (f.score() < best.score() * 0.9) break;
            if (f.shape.kind != best.shape.kind || f.cx != best.cx || f.cz != best.cz) return null; // ikki xil joy ham mos: yana ko'rish kerak
            for (int[] w : f.shape.ways) if (ways.stream().noneMatch(o -> Arrays.equals(o, w))) ways.add(w);
        }
        if (best.score() < least(best.shape)) return null;
        return new Match(new Clue(best.shape.kind, best.cx, best.cz, ways.toArray(new int[0][])), best.shape.name, best.hits, best.misses);
    }

    /** Tekshiruvchi uchun: eng ko'p blok mos kelgan shakllar (chunk burchagi shart qilinmaydi). */
    String explain(Long2ByteOpenHashMap seen, boolean hell) {
        List<Map.Entry<String, Integer>> all = new ArrayList<>();
        for (Shape s : hell ? nether : world) {
            Map<Long, Integer> votes = new HashMap<>();
            for (Long2ByteMap.Entry e : seen.long2ByteEntrySet()) {
                long[] same = e.getByteValue() < WEAK ? s.byCat.get(e.getByteValue()) : null;
                if (same == null) continue;
                for (long c : same) votes.merge(BlockPos.asLong(BlockPos.getX(e.getLongKey()) - BlockPos.getX(c), BlockPos.getY(e.getLongKey()) - BlockPos.getY(c), BlockPos.getZ(e.getLongKey()) - BlockPos.getZ(c)), 1, Integer::sum);
            }
            votes.entrySet().stream().max(Map.Entry.comparingByValue()).ifPresent(v -> all.add(Map.entry(s.kind + " " + s.name + " at " + BlockPos.of(v.getKey()).toShortString(), v.getValue())));
        }
        all.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
        StringBuilder o = new StringBuilder(" | " + all.subList(0, Math.min(4, all.size())));
        if (all.isEmpty()) return "";
        for (Shape s : hell ? nether : world) {
            String[] w = all.getFirst().getKey().split(" at |, ");
            if (!w[0].equals(s.kind + " " + s.name)) continue;
            Map<String, Integer> bad = new java.util.TreeMap<>();
            for (Long2ByteMap.Entry e : seen.long2ByteEntrySet()) {
                int x = BlockPos.getX(e.getLongKey()) - Integer.parseInt(w[1]), y = BlockPos.getY(e.getLongKey()) - Integer.parseInt(w[2]), z = BlockPos.getZ(e.getLongKey()) - Integer.parseInt(w[3]);
                if (x < s.box[0] || y < s.box[1] || z < s.box[2] || x > s.box[3] || y > s.box[4] || z > s.box[5]) continue;
                byte want = s.cells.get(BlockPos.asLong(x, y, z));
                if (want != e.getByteValue() && e.getByteValue() < WEAK) bad.merge("y" + y + ":" + e.getByteValue() + "/" + want, 1, Integer::sum);
            }
            o.append(" zid ").append(bad);
        }
        return o.toString();
    }

    /** Shuncha blok mos kelsa, adashish ehtimoli yo'q darajada; kichik xarobaning o'zi kichik. */
    private static double least(Shape s) {
        int strong = 0;
        for (byte b : s.cells.values()) if (b < WEAK) strong++;
        return Math.max(9, Math.min(16, strong * 0.45));
    }

    /** Eng kam uchraydigan guruhdan bir nechta tayanch blok: {joy, guruh}. */
    private static List<long[]> anchors(Long2ByteOpenHashMap seen) {
        Map<Byte, List<Long>> by = new HashMap<>();
        for (Long2ByteMap.Entry e : seen.long2ByteEntrySet()) if (e.getByteValue() < WEAK) by.computeIfAbsent(e.getByteValue(), k -> new ArrayList<>()).add(e.getLongKey());
        List<Map.Entry<Byte, List<Long>>> groups = new ArrayList<>(by.entrySet());
        groups.sort((a, b) -> a.getValue().size() - b.getValue().size());
        List<long[]> out = new ArrayList<>();
        for (var g : groups) {
            List<Long> l = g.getValue();
            l.sort(null);
            int n = Math.min(10, l.size());
            for (int i = 0; i < n && out.size() < 30; i++) out.add(new long[] {l.get(i * l.size() / n), g.getKey()});
        }
        return out;
    }
}
