package dev.visudo.client.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.visudo.army.Blueprint;
import dev.visudo.army.Cmd;
import dev.visudo.army.Limits;
import dev.visudo.army.Missions;
import dev.visudo.army.Plan;
import dev.visudo.army.PlanJson;
import dev.visudo.core.Schematic;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;

/** {@code visudo/schematics} papkasidagi chizmalar va ulardagi yozuvlarning o'yindagi ma'nosi. */
public final class Blueprints {
    /** Chizmalar uchun chegaralar oddiy missiyanikidan katta: bir tomoni 128 blok, hajmi 400 000 blok. */
    private static final int MAX_EDGE = 128, MAX_VOLUME = 400_000;
    /** Sandiq ichi va tabela matni kabi qo'shimcha ma'lumotlar, dunyodagi joyi bo'yicha. */
    private static final Map<Blueprint, Map<BlockPos, CompoundTag>> EXTRAS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private static final long MAX_FILE = 8L << 20;
    private static final int MAX_LISTED = 100;
    /** Holat yozuvi -> o'yindagi blok; qurib bo'lmaydiganlari bo'sh Optional. */
    private static final Map<String, String> TURNED = new ConcurrentHashMap<>();
    private static final Map<String, Optional<Want>> CACHE = new ConcurrentHashMap<>();

    private Blueprints() {
    }

    /** Qo'yiladigan holat, uning uchun kerak buyum va nechta ketishi. */
    record Want(BlockState state, Item item, int cost) {
    }

    public static Path dir() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("schematics");
    }

    /** Papkadagi fayl nomlari (kengaytmasi bilan), alifbo tartibida. */
    public static List<String> list() {
        try {
            Files.createDirectories(dir());
            Farms.install();
            try (Stream<Path> files = Files.list(dir())) {
                return files.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).filter(Blueprints::isSchematic)
                    .sorted(String.CASE_INSENSITIVE_ORDER).limit(MAX_LISTED).toList();
            }
        } catch (IOException e) {
            return List.of();
        }
    }

    private record Known(long time, int[] size) {
    }

    private static final Map<String, Known> SIZES = new ConcurrentHashMap<>();

    /** Fayldagi chizmaning eni, bo'yi, uzunligi va bloklari soni; o'qib bo'lmasa null. Fayl o'zgarmaguncha eslab qolinadi. */
    public static int[] size(String file) {
        if (file == null || file.isEmpty()) return null;
        try {
            long time = Files.getLastModifiedTime(dir().resolve(file)).toMillis();
            Known k = SIZES.get(file);
            if (k == null || k.time != time) {
                int[] size = null;
                try {
                    Schematic s = read(file);
                    size = new int[] {s.width, s.height, s.length, s.buildOrder().size()};
                } catch (IllegalArgumentException e) {
                    // buzilgan fayl: o'lchami yo'q
                }
                k = new Known(time, size);
                SIZES.put(file, k);
            }
            return k.size;
        } catch (IOException e) {
            return null;
        }
    }

    /** O'yinchi yuborgan chizma faylini papkaga yozadi. Nom faqat oddiy fayl nomi bo'lishi mumkin. */
    static void store(String name, byte[] data) {
        if (!isSchematic(name) || name.length() > 80 || !name.matches("[\\p{L}\\p{N} _.()'-]+") || name.startsWith(".")) throw new IllegalArgumentException("fayl nomi mos emas");
        if (data.length > MAX_FILE) throw new IllegalArgumentException("fayl juda katta");
        try {
            Files.createDirectories(dir());
            Files.write(dir().resolve(name), data);
        } catch (IOException e) {
            throw new IllegalArgumentException("fayl yozilmadi: " + e.getMessage());
        }
    }

    private static boolean isSchematic(String file) {
        String f = file.toLowerCase(Locale.ROOT);
        return f.endsWith(".schem") || f.endsWith(".litematic");
    }

    /** Nom faqat papkadagi ro'yxatdan qidiriladi, shuning uchun u papkadan tashqariga olib chiqa olmaydi. */
    private static String find(String wanted) {
        List<String> all = list();
        for (String f : all) if (f.equalsIgnoreCase(wanted)) return f;
        for (String f : all) if (f.substring(0, f.lastIndexOf('.')).equalsIgnoreCase(wanted)) return f;
        String have = all.isEmpty() ? "papka bo'sh: visudo/schematics ga .schem yoki .litematic fayl soling" : "bor: " + String.join(", ", all);
        throw new IllegalArgumentException((wanted.isBlank() ? "chizma nomi kerak" : "bunday chizma yo'q: " + wanted) + " (" + have + ")");
    }

    static boolean isMission(JsonObject o) {
        return "mission".equals(text(o, "type")) && "schematic".equals(text(o, "preset"));
    }

    private static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : "";
    }

    /** {@code {"type":"mission","preset":"schematic","file":"uy","at":[x,y,z],"workers":2,"clear":true}} buyrug'ini o'qiydi. */
    static Cmd.Mission mission(JsonObject o, Limits lim) {
        String file = find(text(o, "file"));
        if (!(o.get("at") instanceof JsonArray a) || a.size() != 3) throw new IllegalArgumentException("nuqta kerak: \"at\": [x, y, z]");
        int[] at = new int[3];
        for (int i = 0; i < 3; i++) {
            if (!a.get(i).isJsonPrimitive() || !a.get(i).getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("\"at\" faqat sonlardan iborat bo'lsin");
            double v = a.get(i).getAsDouble();
            if (Double.isNaN(v) || Math.abs(v) > 3.0e7) throw new IllegalArgumentException("nuqta noto'g'ri");
            at[i] = (int) Math.floor(v);
        }
        int workers = 2;
        if (o.get("workers") instanceof JsonElement w && w.isJsonPrimitive() && w.getAsJsonPrimitive().isNumber()) workers = w.getAsInt();
        boolean clear = !(o.get("clear") instanceof JsonElement c) || !c.isJsonPrimitive() || c.getAsBoolean();
        int turns = o.get("rotate") instanceof JsonElement r && r.isJsonPrimitive() && r.getAsJsonPrimitive().isNumber() ? r.getAsInt() & 3 : 0;
        Schematic s = read(file);
        Map<String, Integer> skipped = new TreeMap<>();
        Rotation turn = Rotation.values()[turns];
        Blueprint plan = Blueprint.of(file.substring(0, file.lastIndexOf('.')), s, at[0], at[1], at[2], turns, state -> {
            Want w = want(state);
            if (w != null) return turns == 0 ? state : TURNED.computeIfAbsent(turns + state, k -> BlockStateParser.serialize(w.state().rotate(turn)));
            // oqayotgan suv o'zi paydo bo'ladi, u yo'qolgan blok emas
            if (!flowing(state)) skipped.merge(state.replaceFirst("\\[.*", "").replace("minecraft:", ""), 1, Integer::sum);
            return null;
        });
        EXTRAS.put(plan, extras(file, s, plan.box, turns));
        if (plan.cells().isEmpty()) throw new IllegalArgumentException("chizmada quriladigan blok yo'q");
        workers = Math.max(1, Math.min(lim.maxParts(), workers));
        Plan p = Missions.schematic(plan, workers, clear);
        PlanJson.Parsed checked = PlanJson.check(p.title(), p.jobs(), new Limits(lim.originX(), lim.originZ(), lim.maxDistance(), lim.minY(), lim.maxY(),
            MAX_VOLUME, MAX_EDGE, lim.maxJobs(), lim.maxParts(), lim.blockOk()));
        if (checked.dropped() > 0) throw new IllegalArgumentException(checked.warnings().get(0));
        List<String> notes = new ArrayList<>(checked.warnings());
        if (!skipped.isEmpty()) notes.add("chizmadagi bu bloklar qurilmaydi: " + amounts(skipped));
        return new Cmd.Mission(checked.plan(), workers, notes);
    }

    /** Notekis yer: binoning tagi bo'sh qolgan joylarga (eng ko'pi shuncha blok chuqurlikda) tuproq poydevor qo'shiladi. */
    private static final int MAX_BASE = 6;

    static Plan onGround(ServerLevel lv, Plan p) {
        Blueprint old = null;
        for (dev.visudo.army.JobSpec j : p.jobs()) if (j.blueprint() != null) old = j.blueprint();
        if (old == null) return p;
        int y0 = old.box.y1();
        List<Blueprint.Cell> base = new ArrayList<>();
        for (Blueprint.Cell c : old.cells()) {
            if (c.y() != y0) continue;
            BlockPos at = new BlockPos(c.x(), y0, c.z());
            if (!lv.hasChunkAt(at) || !Block.isShapeFullBlock(want(c.state()).state().getCollisionShape(lv, at))) continue;
            int deep = 0;
            while (deep <= MAX_BASE && hollow(lv, at.below(deep + 1))) deep++;
            if (deep > MAX_BASE) continue; // jar yoki havodagi bino: ustun qo'yilmaydi
            for (int k = 1; k <= deep; k++) base.add(new Blueprint.Cell(c.x(), y0 - k, c.z(), "minecraft:dirt"));
        }
        if (base.isEmpty()) return p;
        base.sort(java.util.Comparator.comparingInt(Blueprint.Cell::y));
        Blueprint grown = old.onBase(base);
        Map<BlockPos, CompoundTag> extra = EXTRAS.get(old);
        if (extra != null) EXTRAS.put(grown, extra);
        return dev.visudo.army.Missions.onBase(p, old, grown);
    }

    private static boolean hollow(ServerLevel lv, BlockPos p) {
        BlockState st = lv.getBlockState(p);
        return !lv.isOutsideBuildHeight(p.getY()) && (st.isAir() || st.canBeReplaced());
    }

    private static Schematic read(String file) {
        Path p = dir().resolve(file);
        try {
            if (Files.size(p) > MAX_FILE) throw new IllegalArgumentException("chizma fayli juda katta (eng ko'pi 8 MB)");
            try (InputStream in = Files.newInputStream(p)) {
                return Schematic.read(in);
            }
        } catch (IOException | ClassCastException e) {
            throw new IllegalArgumentException("chizma o'qilmadi (" + file + "): " + e.getMessage());
        }
    }

    /** Fayldagi blok ma'lumotlarini (sandiq, tabela) burilgan chizmadagi joyiga bog'laydi. */
    private static Map<BlockPos, CompoundTag> extras(String file, Schematic s, dev.visudo.army.Box box, int turns) {
        Map<BlockPos, CompoundTag> out = new java.util.HashMap<>();
        CompoundTag root;
        try {
            root = NbtIo.readCompressed(dir().resolve(file), NbtAccounter.create(256L << 20));
        } catch (IOException | RuntimeException e) {
            return out; // bloklar baribir quriladi, faqat ichidagi narsalarsiz
        }
        if (root.getCompound("Regions").isPresent()) {
            CompoundTag regions = root.getCompoundOrEmpty("Regions");
            int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
            for (String k : regions.keySet()) for (int i = 0; i < 3; i++) min[i] = Math.min(min[i], corner(regions.getCompoundOrEmpty(k), i));
            for (String k : regions.keySet()) {
                CompoundTag r = regions.getCompoundOrEmpty(k);
                for (CompoundTag t : compounds(r, "TileEntities")) {
                    put(out, s, box, turns, t.getIntOr("x", 0) + corner(r, 0) - min[0], t.getIntOr("y", 0) + corner(r, 1) - min[1],
                        t.getIntOr("z", 0) + corner(r, 2) - min[2], t);
                }
            }
            return out;
        }
        if (root.getCompound("Schematic").isPresent()) root = root.getCompoundOrEmpty("Schematic");
        CompoundTag holder = root.getCompound("Blocks").orElse(root);
        for (CompoundTag t : compounds(holder, "BlockEntities")) {
            int[] p = t.getIntArray("Pos").orElse(new int[0]);
            if (p.length != 3) continue;
            CompoundTag data = t.getCompound("Data").map(CompoundTag::copy).orElseGet(t::copy);
            data.putString("id", t.getStringOr("Id", data.getStringOr("id", "")));
            put(out, s, box, turns, p[0], p[1], p[2], data);
        }
        return out;
    }

    private static List<CompoundTag> compounds(CompoundTag t, String key) {
        List<CompoundTag> out = new ArrayList<>();
        for (net.minecraft.nbt.Tag e : t.getListOrEmpty(key)) if (e instanceof CompoundTag c) out.add(c);
        return out;
    }

    private static int corner(CompoundTag region, int axis) {
        String k = "xyz".substring(axis, axis + 1);
        int size = region.getCompoundOrEmpty("Size").getIntOr(k, 1);
        return region.getCompoundOrEmpty("Position").getIntOr(k, 0) + (size < 0 ? size + 1 : 0);
    }

    private static void put(Map<BlockPos, CompoundTag> out, Schematic s, dev.visudo.army.Box box, int turns, int x, int y, int z, CompoundTag t) {
        int[] at = Blueprint.turn(x, z, s.width, s.length, turns);
        out.put(new BlockPos(box.x1() + at[0], box.y1() + y, box.z1() + at[1]), t);
    }

    static CompoundTag extra(Blueprint plan, BlockPos p) {
        Map<BlockPos, CompoundTag> m = EXTRAS.get(plan);
        return m == null ? null : m.get(p);
    }

    private static boolean flowing(String state) {
        return (state.startsWith("minecraft:water[") || state.startsWith("minecraft:lava[")) && !state.contains("level=0");
    }

    /** "oak_planks 120, stone 64 va yana 3 tur". */
    static String amounts(Map<String, Integer> m) {
        List<Map.Entry<String, Integer>> all = new ArrayList<>(m.entrySet());
        all.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(6, all.size()); i++) {
            if (i > 0) b.append(", ");
            b.append(all.get(i).getKey()).append(' ').append(all.get(i).getValue());
        }
        if (all.size() > 6) b.append(" va yana ").append(all.size() - 6).append(" tur");
        return b.toString();
    }

    /** Chizma yozuvi bildirgan blok; noma'lum, taqiqlangan yoki buyumi yo'q (suv, olov...) bo'lsa null. */
    static Want want(String state) {
        return CACHE.computeIfAbsent(state, Blueprints::parse).orElse(null);
    }

    private static Optional<Want> parse(String text) {
        if (text.equals("minecraft:water") || text.startsWith("minecraft:water[")) {
            return flowing(text) ? Optional.empty() : Optional.of(new Want(Blocks.WATER.defaultBlockState(), Items.WATER_BUCKET, 1));
        }
        if (text.equals("minecraft:lava") || text.startsWith("minecraft:lava[")) {
            return flowing(text) ? Optional.empty() : Optional.of(new Want(Blocks.LAVA.defaultBlockState(), Items.LAVA_BUCKET, 1));
        }
        BlockState st;
        try {
            st = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
        } catch (CommandSyntaxException e) {
            // boshqa versiyada yozilgan xususiyat: blokning o'zi tanish bo'lsa, odatiy holati olinadi
            net.minecraft.world.level.block.Block b = ArmyHub.blockOf(text.replaceFirst("\\[.*", ""));
            if (b == null) return Optional.empty();
            st = b.defaultBlockState();
        }
        if (ArmyHub.denied(st.getBlock())) return Optional.empty();
        // barglar qurilgach to'kilib ketmasin
        if (st.hasProperty(BlockStateProperties.PERSISTENT)) st = st.setValue(BlockStateProperties.PERSISTENT, true);
        Item item = st.getBlock().asItem();
        if (item == Items.AIR || (!st.getFluidState().isEmpty() && !st.hasProperty(BlockStateProperties.WATERLOGGED))) return Optional.empty();
        return Optional.of(new Want(st, item, cost(st)));
    }

    private static int cost(BlockState st) {
        if (st.hasProperty(BlockStateProperties.SLAB_TYPE)) return st.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
        for (IntegerProperty p : List.of(BlockStateProperties.LAYERS, BlockStateProperties.CANDLES, BlockStateProperties.PICKLES,
            BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT, BlockStateProperties.SEGMENT_AMOUNT)) {
            if (st.hasProperty(p)) return st.getValue(p);
        }
        return 1;
    }

    /** Ikki katakli blokning (eshik, baland gul, karavot) ikkinchi yarmi turadigan joy; oddiy blokda null. */
    static BlockPos otherHalf(BlockPos pos, BlockState st) {
        if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            return st.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }
        if (st.hasProperty(BlockStateProperties.BED_PART)) {
            net.minecraft.core.Direction d = st.getValue(BlockStateProperties.HORIZONTAL_FACING);
            return pos.relative(st.getValue(BlockStateProperties.BED_PART) == BedPart.FOOT ? d : d.getOpposite());
        }
        return null;
    }
}
