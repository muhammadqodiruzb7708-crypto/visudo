package dev.visudo.client.army;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.visudo.core.SeedCracker;
import dev.visudo.core.SeedCracker.Clue;
import dev.visudo.core.SeedCracker.Kind;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Botlarning umumiy daftari: ko'rgan inshootlari va biomlari bitta faylga ({@code visudo/atlas/<dunyo>.json}) yig'iladi. Ma'lumot
 * yetarli bo'lgach dunyo sidi shulardan hisoblab topiladi va stronghold, qal'a va boshqa joylar xaritaga tushadi. O'yindagi sid,
 * {@code /seed} yoki {@code /locate} ishlatilmaydi.
 */
final class Atlas {
    private static final Logger LOG = LoggerFactory.getLogger("visudo/atlas");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static Atlas now;

    /** Tanilgan inshoot. */
    record Relic(Clue clue, String look, String by, int day, boolean[] wrong) {
        boolean nether() {
            return clue.kind() == Kind.FORTRESS || clue.kind() == Kind.NETHER_PORTAL;
        }

        int x() {
            return clue.x() * 16 + 8;
        }

        int z() {
            return clue.z() * 16 + 8;
        }
    }

    /** Hali tanilmagan inshoot: qo'l bilan qo'yilgandek bloklar ko'ringan joy. */
    static final class Suspect {
        final ResourceKey<Level> dim;
        final BlockPos at;
        final Long2ByteOpenHashMap seen = new Long2ByteOpenHashMap();
        final String by;
        long time;
        int layer, tried;
        boolean busy, closed;
        /** Uni ko'rib chiqayotgan birlik. */
        String claimed = "";
        long claimedAt;

        Suspect(ResourceKey<Level> dim, BlockPos at, String by) {
            this.dim = dim;
            this.at = at;
            this.by = by;
        }

        double far(double x, double z) {
            return Math.hypot(at.getX() - x, at.getZ() - z);
        }
    }

    final List<Relic> relics = new ArrayList<>();
    final List<Suspect> suspects = new ArrayList<>();
    final List<SeedMap.Sighting> biomes = new ArrayList<>();
    /** Topilgan sidlar: pastki 48 bit va to'liq (aniqlanmagan bo'lsa null). */
    Long low, full;
    List<SeedMap.Spot> spots = List.of();
    String status = "Inshoot izlanmoqda";
    double progress = -1;

    private final Path file;
    private final MinecraftServer server;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "visudo-atlas");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private final ConcurrentLinkedQueue<Runnable> inbox = new ConcurrentLinkedQueue<>();
    private volatile boolean closed;
    private Relics shapes;
    private SeedMap map;
    private boolean solving, dirty, plain = true;
    private int solvedWith, biomesTried;
    private long budgetTick = -1, savedAt;
    private int looks;
    /** Ko'rib chiqilgan hududlar (64 blokli kataklar), olam bo'yicha. */
    private final java.util.Map<ResourceKey<Level>, LongOpenHashSet> walked = new java.util.HashMap<>();
    private final java.util.Map<String, double[]> steps = new java.util.HashMap<>();
    private final java.util.Map<String, String> stepBiome = new java.util.HashMap<>();

    private Atlas(MinecraftServer s, Path file) {
        this.server = s;
        this.file = file;
    }

    static Atlas get() {
        return now;
    }

    static void open(MinecraftServer s, Path file) {
        close();
        Atlas a = new Atlas(s, file);
        a.load();
        now = a;
    }

    static void close() {
        Atlas a = now;
        now = null;
        if (a == null) return;
        a.closed = true;
        a.worker.shutdownNow();
        a.save();
    }

    // ---- fayl ----

    private void load() {
        try {
            if (!Files.exists(file)) return;
            JsonObject o = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement e : o.getAsJsonArray("inshootlar")) {
                JsonObject j = e.getAsJsonObject();
                JsonArray w = j.getAsJsonArray("belgi");
                int[][] ways = new int[w.size()][];
                for (int i = 0; i < ways.length; i++) ways[i] = GSON.fromJson(w.get(i), int[].class);
                relics.add(new Relic(new Clue(Kind.valueOf(j.get("kod").getAsString()), j.get("chunkX").getAsInt(), j.get("chunkZ").getAsInt(), ways), j.get("korinish").getAsString(), j.get("topgan").getAsString(),
                    j.get("kun").getAsInt(), new boolean[] {j.has("shubhali") && j.get("shubhali").getAsBoolean()}));
            }
            for (JsonElement e : o.getAsJsonArray("biomlar")) {
                JsonObject j = e.getAsJsonObject();
                biomes.add(new SeedMap.Sighting(j.get("x").getAsInt() >> 2, j.get("y").getAsInt() >> 2, j.get("z").getAsInt() >> 2, j.get("biom").getAsString()));
            }
            if (o.has("sid48")) low = Long.parseLong(o.get("sid48").getAsString());
            if (o.has("sid")) full = Long.parseLong(o.get("sid").getAsString());
            if (low != null) solvedWith = relics.size();
            if (full != null) status = "Sid topilgan";
            if (o.has("joylar")) {
                List<SeedMap.Spot> l = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("joylar")) {
                    JsonObject j = e.getAsJsonObject();
                    l.add(new SeedMap.Spot(j.get("kod").getAsString(), j.get("nether").getAsBoolean(), j.get("x").getAsInt(), j.get("z").getAsInt()));
                }
                spots = List.copyOf(l);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read the atlas", e);
        }
    }

    private void save() {
        dirty = false;
        JsonObject o = new JsonObject();
        o.addProperty("izoh", "Botlar ko'rgan inshoot va biomlar; sid shulardan hisoblangan");
        o.addProperty("holat", status);
        if (full != null) o.addProperty("sid", full.toString());
        if (low != null) o.addProperty("sid48", low.toString());
        JsonArray a = new JsonArray();
        for (Relic r : relics) {
            JsonObject j = new JsonObject();
            j.addProperty("tur", r.clue.kind().title);
            j.addProperty("kod", r.clue.kind().name());
            j.addProperty("x", r.x());
            j.addProperty("z", r.z());
            j.addProperty("chunkX", r.clue.x());
            j.addProperty("chunkZ", r.clue.z());
            j.addProperty("korinish", r.look);
            j.addProperty("topgan", r.by);
            j.addProperty("kun", r.day);
            if (r.wrong[0]) j.addProperty("shubhali", true);
            j.add("belgi", GSON.toJsonTree(r.clue.ways()));
            a.add(j);
        }
        o.add("inshootlar", a);
        JsonArray p = new JsonArray();
        for (SeedMap.Spot s : spots) {
            JsonObject j = new JsonObject();
            j.addProperty("tur", SeedMap.title(s.kind()));
            j.addProperty("kod", s.kind());
            j.addProperty("nether", s.nether());
            j.addProperty("x", s.x());
            j.addProperty("z", s.z());
            p.add(j);
        }
        o.add("joylar", p);
        JsonArray b = new JsonArray();
        for (SeedMap.Sighting s : biomes) {
            JsonObject j = new JsonObject();
            j.addProperty("biom", s.biome());
            j.addProperty("x", s.qx() * 4);
            j.addProperty("y", s.qy() * 4);
            j.addProperty("z", s.qz() * 4);
            b.add(j);
        }
        o.add("biomlar", b);
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(o), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOG.warn("Could not save the atlas", e);
        }
    }

    // ---- ko'rish ----

    private static final Block[] LAND = {Blocks.BELL, Blocks.CRYING_OBSIDIAN, Blocks.GOLD_BLOCK, Blocks.NETHERRACK, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.BLUE_TERRACOTTA, Blocks.SANDSTONE_STAIRS, Blocks.MOSSY_COBBLESTONE, Blocks.SNOW_BLOCK},
        WET = {Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.POLISHED_GRANITE, Blocks.POLISHED_DIORITE, Blocks.SANDSTONE_STAIRS, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.SMOOTH_SANDSTONE,
            Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.JUNGLE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS, Blocks.OAK_TRAPDOOR, Blocks.SPRUCE_TRAPDOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.JUNGLE_TRAPDOOR,
            Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_SPRUCE_LOG},
        HELL = {Blocks.NETHER_BRICK_FENCE, Blocks.NETHER_BRICKS, Blocks.CRYING_OBSIDIAN, Blocks.GOLD_BLOCK, Blocks.OBSIDIAN};

    /** Har tickda har bir birlik uchun (egasi uchun ham): yangi narsa ko'rindimi. */
    void observe(String id, String name, ServerPlayer m, Sight sight, ServerLevel lv, long tick) {
        if (!plain || lv.dimension() == Level.END) return;
        if (tick != budgetTick) {
            budgetTick = tick;
            looks = 160;
        }
        int k = id.hashCode() & 15;
        if ((tick + k) % 60 == 0) glance(name, m, sight, lv);
        if ((tick + k) % 20 == 0) {
            walked.computeIfAbsent(lv.dimension(), d -> new LongOpenHashSet()).add(cell(m.getBlockX(), m.getBlockZ()));
            spy(name, m, sight, lv, tick);
            if (lv.dimension() == Level.OVERWORLD) biome(id, m, lv);
        }
        if ((tick + k) % 100 == 0 && lv.dimension() == Level.OVERWORLD && m.getY() < 60) shaft(name, m, sight, lv);
        if (looks <= 0) return;
        for (Suspect s : suspects) {
            if (s.closed || s.dim != lv.dimension() || s.far(m.getX(), m.getZ()) > 74 || Math.abs(s.at.getY() - m.getY()) > 60) continue;
            collect(s, m, sight, lv);
            if (looks <= 0) return;
        }
    }

    private static long cell(int x, int z) {
        return (long) (x >> 6) << 32 ^ (z >> 6) & 0xffffffffL;
    }

    boolean walked(ResourceKey<Level> dim, int x, int z) {
        LongOpenHashSet w = walked.get(dim);
        return w != null && w.contains(cell(x, z));
    }

    void walk(ResourceKey<Level> dim, int x, int z) {
        walked.computeIfAbsent(dim, d -> new LongOpenHashSet()).add(cell(x, z));
    }

    private static boolean wet(ServerLevel lv, BlockPos p) {
        for (int x = -4; x <= 4; x += 2) for (int z = -4; z <= 4; z += 2) for (int y = -2; y <= 4; y += 2) if (lv.hasChunkAt(p.offset(x, y, z)) && lv.getFluidState(p.offset(x, y, z)).is(FluidTags.WATER)) return true;
        return false;
    }

    /** Inshootga xos blok ko'rindimi: shunday joy "tekshirilsin" deb belgilanadi. */
    private void spy(String name, ServerPlayer m, Sight sight, ServerLevel lv, long tick) {
        boolean hell = lv.dimension() == Level.NETHER;
        BlockPos[] found = new BlockPos[1];
        double[] near = {110 * 110};
        for (int g = 0; g < (hell ? 1 : 2); g++) {
            boolean sea = g == 1;
            for (Block b : hell ? HELL : sea ? WET : LAND) {
                int[] n = new int[1];
                sight.each(lv, b, p -> n[0]++);
                if (b == Blocks.NETHERRACK && n[0] > 200) continue;
                sight.each(lv, b, p -> {
                    double dx = BlockPos.getX(p) - m.getX(), dz = BlockPos.getZ(p) - m.getZ(), d = dx * dx + dz * dz;
                    if (d >= near[0] || covered(lv.dimension(), p)) return;
                    BlockPos q = BlockPos.of(p);
                    if (!lv.hasChunkAt(q) || !lv.getBlockState(q).is(b) || sea && !wet(lv, q) || m instanceof Bot bot && bot.own.contains(p)) return;
                    if (b == Blocks.SNOW_BLOCK && many(lv, q)) return; // tog' yonbag'ridagi tabiiy qor
                    near[0] = d;
                    found[0] = q;
                });
            }
            if (found[0] != null) break;
        }
        if (found[0] == null || suspects.size() > 400) return;
        Suspect s = new Suspect(lv.dimension(), found[0], name);
        suspects.add(s);
    }

    private static final java.util.Set<Block> STRIKING = java.util.Set.of(Blocks.BELL, Blocks.CRYING_OBSIDIAN, Blocks.GOLD_BLOCK, Blocks.CUT_SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.SANDSTONE_STAIRS, Blocks.BLUE_TERRACOTTA,
        Blocks.MOSSY_COBBLESTONE, Blocks.SNOW_BLOCK, Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.JUNGLE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);

    /** Atrofga bir qarab, ko'zga tashlanadigan (tabiatda uchramaydigan) blokni izlaydi; faqat haqiqatan ko'rinib turgani hisob. */
    private void glance(String name, ServerPlayer m, Sight sight, ServerLevel lv) {
        if (lv.dimension() != Level.OVERWORLD || suspects.size() > 400) return;
        BlockPos p = sight.find(lv, m, 100, st -> STRIKING.contains(st.getBlock()), q -> {
            if (covered(lv.dimension(), q.asLong()) || m instanceof Bot bot && bot.own.contains(q.asLong())) return Double.POSITIVE_INFINITY;
            BlockState st = lv.getBlockState(q);
            boolean sea = st.is(net.minecraft.tags.BlockTags.PLANKS) || st.is(net.minecraft.tags.BlockTags.STONE_BRICKS);
            return sea && !wet(lv, q) || st.is(Blocks.SNOW_BLOCK) && many(lv, q) ? Double.POSITIVE_INFINITY : 0;
        });
        if (p != null) suspects.add(new Suspect(lv.dimension(), p, name));
    }

    /** Tog' yonbag'ridagi tabiiy qor: atrofi ham qor. */
    private static boolean many(ServerLevel lv, BlockPos q) {
        int n = 0;
        for (int x = -12; x <= 12; x += 3) for (int z = -12; z <= 12; z += 3) for (int y = -4; y <= 4; y += 2) if (lv.hasChunkAt(q.offset(x, 0, z)) && lv.getBlockState(q.offset(x, y, z)).is(Blocks.SNOW_BLOCK)) n++;
        return n > 16;
    }

    private boolean covered(ResourceKey<Level> dim, long p) {
        int x = BlockPos.getX(p), y = BlockPos.getY(p), z = BlockPos.getZ(p);
        for (Suspect s : suspects) if (s.dim == dim && Math.abs(s.at.getX() - x) < 30 && Math.abs(s.at.getZ() - z) < 30 && Math.abs(s.at.getY() - y) < 24) return true;
        for (Relic r : relics) {
            int wide = r.clue.kind() == Kind.VILLAGE ? 100 : r.clue.kind() == Kind.FORTRESS ? 160 : 40;
            if (r.nether() == (dim == Level.NETHER) && r.clue.kind() != Kind.MINESHAFT && Math.abs(r.x() - x) < wide && Math.abs(r.z() - z) < wide) return true;
        }
        return false;
    }

    private static final int WIDE = 28;

    /** Shubhali joy atrofidagi bloklardan botga ko'rinib turganlarini yig'adi; har chaqiriqda bitta qatlam. */
    private void collect(Suspect s, ServerPlayer m, Sight sight, ServerLevel lv) {
        s.time++;
        int span = 40, y = s.at.getY() - 18 + s.layer++ % span;
        if (y <= lv.getMinY() || y >= lv.getMinY() + lv.getHeight()) return;
        int x0 = s.at.getX() - WIDE, x1 = s.at.getX() + WIDE, z0 = s.at.getZ() - WIDE, z1 = s.at.getZ() + WIDE;
        var eye = m.getEyePosition();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                LevelChunkSection sec = ch.getSection(ch.getSectionIndex(y));
                if (sec.hasOnlyAir()) continue;
                for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++) {
                    for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++) {
                        BlockState st = sec.getBlockState(x & 15, y & 15, z & 15);
                        if (st.isAir()) continue;
                        byte c = Relics.cat(st);
                        long k = BlockPos.asLong(x, y, z);
                        if (c == Relics.NONE || c >= Relics.WEAK || s.seen.containsKey(k)) continue;
                        if (looks <= 0 || (x * 31 + z * 17 + s.time) % 3 == 0 && looks < 60) continue; // ulgurmagani keyingi aylanishda
                        looks--;
                        if (sight.sees(lv, eye, new BlockPos(x, y, z), 72)) s.seen.put(k, c);
                    }
                }
            }
        }
        if (!s.busy && s.layer % 10 == 0 && s.seen.size() >= 9 && s.seen.size() >= s.tried + Math.max(3, s.tried / 8)) recognise(s, lv);
    }

    /** Tekshiruvchi uchun. */
    String explain(Suspect s) {
        return shapes == null ? "" : shapes.explain(s.seen, s.dim == Level.NETHER);
    }

    private void recognise(Suspect s, ServerLevel lv) {
        s.busy = true;
        s.tried = s.seen.size();
        if (shapes == null) shapes = new Relics(server.overworld());
        Long2ByteOpenHashMap copy = new Long2ByteOpenHashMap(s.seen);
        boolean hell = lv.dimension() == Level.NETHER;
        later(() -> shapes.match(copy, hell), r -> {
            s.busy = false;
            if (r == null || s.closed) return;
            s.closed = true;
            add(new Relic(r.clue(), r.name(), s.by, day(), new boolean[1]));
        });
    }

    /** Hisobni alohida oqimda bajaradi, natijasini server oqimiga qaytaradi. */
    private <T> void later(java.util.function.Supplier<T> job, Consumer<T> then) {
        worker.execute(() -> {
            T r = null;
            try {
                r = job.get();
            } catch (RuntimeException e) {
                LOG.warn("Atlas job failed", e);
            }
            T out = r;
            if (!closed) inbox.add(() -> then.accept(out));
        });
    }

    private int day() {
        return (int) (server.overworld().getDayTime() / 24000);
    }

    /** Kelib tekshirdi, lekin hech qaysi inshootga o'xshamadi. */
    void dismiss(Suspect s) {
        s.closed = true;
    }

    private void add(Relic r) {
        for (Relic o : relics) if (o.clue.kind() == r.clue.kind() && o.clue.x() == r.clue.x() && o.clue.z() == r.clue.z()) return;
        // suv bo'yidagi qishloq uylarining taxtasi kema bo'lagiga o'xshab ketadi: qishloq yonidagi "kema" hisobga olinmaydi
        if (r.clue.kind() == Kind.SHIPWRECK && relics.stream().anyMatch(o -> o.clue.kind() == Kind.VILLAGE && near(o, r))) return;
        if (r.clue.kind() == Kind.VILLAGE) relics.removeIf(o -> o.clue.kind() == Kind.SHIPWRECK && near(o, r));
        relics.add(r);
        dirty = true;
        ArmyHub.say(r.by + " topdi: " + r.clue.kind().title + " (" + r.x() + ", " + r.z() + ")" + (low == null ? " - sidga " + percent() + "%" : ""));
        if (low != null && !SeedCracker.fits(low, r.clue)) r.wrong[0] = true;
        long bad = relics.stream().filter(o -> o.wrong[0]).count();
        if (low != null && bad >= 2 && bad * 3 > relics.size()) { // sid adashib topilgan: qaytadan hisoblaydi
            low = full = null;
            spots = List.of();
            solvedWith = 0;
            for (Relic o : relics) o.wrong[0] = false;
        }
    }

    private static boolean near(Relic a, Relic b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z()) < 110;
    }

    /** Sidni topish uchun ma'lumotning necha foizi yig'ildi. */
    int percent() {
        List<Clue> c = clues();
        double b = SeedCracker.bits(c) / SeedCracker.ENOUGH, w = SeedCracker.work(c);
        int p = (int) Math.min(99, b * 100);
        return low != null ? 100 : b >= 1 && w > SeedCracker.LIMIT ? 95 : p;
    }

    private List<Clue> clues() {
        List<Clue> l = new ArrayList<>();
        for (Relic r : relics) if (!r.wrong[0]) l.add(r.clue);
        return l;
    }

    /** Bot turgan joyining biomini yozib boradi (F3 dagi yozuv); chegarada emas, biom ichidagisini. */
    private void biome(String id, ServerPlayer m, ServerLevel lv) {
        if (m.getY() < 55 || biomes.size() >= 600) return;
        String b = lv.getBiome(m.blockPosition()).unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        double[] was = steps.get(id);
        if (b.isEmpty() || was == null || !b.equals(stepBiome.get(id)) || Math.hypot(was[0] - m.getX(), was[2] - m.getZ()) > 40) {
            steps.put(id, new double[] {m.getX(), m.getY(), m.getZ()});
            stepBiome.put(id, b);
            return;
        }
        if (Math.hypot(was[0] - m.getX(), was[2] - m.getZ()) < 14) return;
        int x = (int) (was[0] + m.getX()) / 2, y = (int) m.getY(), z = (int) (was[2] + m.getZ()) / 2;
        steps.put(id, new double[] {m.getX(), m.getY(), m.getZ()});
        for (SeedMap.Sighting s : biomes) {
            double d = Math.hypot(s.qx() * 4 - x, s.qz() * 4 - z);
            if (d < (s.biome().equals(b) ? 72 : 24)) return;
        }
        biomes.add(new SeedMap.Sighting(x >> 2, y >> 2, z >> 2, b));
        dirty = true;
    }

    /**
     * Tashlandiq shaxtaning birinchi xonasi: poli tuproq, burchagi doim chunkning (2, 2) katagida. Yon devori ham ko'ringan bo'lishi
     * kerak: shunda bu tasodifiy tuproq uyumi emas.
     */
    private void shaft(String name, ServerPlayer m, Sight sight, ServerLevel lv) {
        if (!sight.met(lv, b -> b == Blocks.RAIL || b == Blocks.COBWEB || b == Blocks.OAK_PLANKS || b == Blocks.OAK_FENCE || b == Blocks.DARK_OAK_PLANKS)) return;
        var eye = m.getEyePosition();
        int bx = m.getBlockX() >> 4, bz = m.getBlockZ() >> 4;
        for (int cx = bx - 2; cx <= bx + 1; cx++) {
            for (int cz = bz - 2; cz <= bz + 1; cz++) {
                if (!lv.hasChunk(cx, cz) || !lv.hasChunk(cx + 1, cz + 1)) continue;
                int x0 = cx * 16 + 2, z0 = cz * 16 + 2;
                for (int y = m.getBlockY() - 8; y <= m.getBlockY() + 4; y++) {
                    if (!floor(lv, x0 + 3, y, z0 + 3) || !floor(lv, x0 + 6, y, z0 + 6)) continue;
                    int dirt = 0, seen = 0, side = 0;
                    for (int x = 0; x < 8; x++) {
                        for (int z = 0; z < 8; z++) {
                            BlockPos p = new BlockPos(x0 + x, y, z0 + z);
                            if (!floor(lv, p.getX(), y, p.getZ())) continue;
                            dirt++;
                            if (sight.sees(lv, eye, p, 40)) seen++;
                        }
                        if (!lv.getBlockState(new BlockPos(x0 + x, y, z0 - 1)).is(Blocks.DIRT)) side++;
                        if (!lv.getBlockState(new BlockPos(x0 - 1, y, z0 + x)).is(Blocks.DIRT)) side++;
                    }
                    if (dirt < 58 || seen < 34 || side < 13) continue;
                    add(new Relic(new Clue(Kind.MINESHAFT, cx, cz, new int[][] {{SeedCracker.DOUBLE, 4, 1}}), "tuproq polli xona", name, day(), new boolean[1]));
                    return;
                }
            }
        }
    }

    private static boolean floor(ServerLevel lv, int x, int y, int z) {
        return lv.getBlockState(new BlockPos(x, y, z)).is(Blocks.DIRT) && lv.getBlockState(new BlockPos(x, y + 1, z)).isAir();
    }

    // ---- hisoblash ----

    void tick(long tick) {
        for (Runnable r; (r = inbox.poll()) != null; ) r.run();
        if (plain && map == null) {
            map = SeedMap.of(server);
            plain = map != null;
            if (!plain) status = "Bu dunyo tabiiy emas: sidni aniqlab bo'lmaydi";
        }
        if (dirty && tick - savedAt > 100) {
            savedAt = tick;
            save();
        }
        if (!plain || solving || tick % 20 != 0) return;
        if (low == null) {
            List<Clue> c = clues();
            if (c.size() > solvedWith && SeedCracker.ready(c)) solve(c);
            else if (progress < 0) status = c.isEmpty() ? "Inshoot izlanmoqda" : c.size() + " inshoot, " + percent() + "%";
        } else if (full == null && biomes.size() >= SeedMap.ENOUGH && biomes.size() >= biomesTried + 6) {
            finish(new long[] {low});
        } else if (full == null && progress < 0) {
            status = "Sidning 48 biti topildi, biomlar yig'ilmoqda (" + biomes.size() + "/" + SeedMap.ENOUGH + ")";
        }
    }

    private static int threads() {
        return Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
    }

    private record Answer(long[] lows, int dropped) {
    }

    private void solve(List<Clue> c) {
        solving = true;
        solvedWith = c.size();
        status = "Sid hisoblanmoqda";
        progress = 0;
        List<Relic> used = new ArrayList<>(relics);
        used.removeIf(r -> r.wrong[0]);
        long began = System.nanoTime();
        later(() -> {
            int[] dropped = new int[1];
            return new Answer(SeedCracker.solve(c, threads(), 256, () -> closed, p -> progress = p, dropped), dropped[0]);
        }, a -> {
            solving = false;
            progress = -1;
            if (a == null || a.lows.length == 0) {
                status = "Kuzatuvlar bir-biriga mos kelmadi, yana inshoot kerak";
                return;
            }
            LOG.info("Seed candidates {} from {} clues in {} ms", a.lows.length, c.size(), (System.nanoTime() - began) / 1000000);
            if (a.lows.length > 1) {
                status = a.lows.length + " ta sid mos keldi, yana inshoot kerak";
                if (a.lows.length <= 8 && biomes.size() >= SeedMap.ENOUGH) finish(a.lows);
                return;
            }
            if (a.dropped >= 0) used.get(a.dropped).wrong[0] = true;
            low = a.lows[0];
            LOG.info("Seed low bits {} (dropped clue {})", low, a.dropped);
            dirty = true;
            ArmyHub.say("Sidning asosiy qismi topildi (" + c.size() + " inshootdan). Endi biomlar bilan to'liq sid aniqlanmoqda");
            finish(a.lows);
        });
    }

    private double centreX, centreZ;

    /** Egasi uzoqqa ketsa, xarita uning atrofidagi joylar bilan yangilanadi ({@code x}, {@code z} - oddiy olam hisobida). */
    void follow(double x, double z) {
        if (full == null || solving || Math.hypot(x - centreX, z - centreZ) < 1200) return;
        centreX = x;
        centreZ = z;
        solving = true;
        long seed = full;
        later(() -> map.spots(seed, (int) x, (int) z, 4), l -> {
            solving = false;
            if (l == null) return;
            spots = l;
            dirty = true;
        });
    }

    private record Full(long low, Long full, List<SeedMap.Spot> spots) {
    }

    /** Yuqori bitlar va xarita. Biomlar yetmasa ham, pastki bitlarga ko'ra taxminiy xarita chiqadi. */
    private void finish(long[] lows) {
        solving = true;
        biomesTried = biomes.size();
        progress = 0;
        status = "To'liq sid aniqlanmoqda";
        List<SeedMap.Sighting> seen = List.copyOf(biomes);
        BlockPos spawn = server.overworld().getRespawnData().pos();
        centreX = spawn.getX();
        centreZ = spawn.getZ();
        later(() -> {
            if (seen.size() >= SeedMap.ENOUGH) {
                for (long l : lows) {
                    Long f = map.upper(l, seen, threads(), () -> closed);
                    if (f != null) return new Full(l, f, map.spots(f, spawn.getX(), spawn.getZ(), 4));
                }
            }
            return lows.length > 1 ? null : new Full(lows[0], null, map.spots(SeedMap.likely(lows[0]).getFirst(), spawn.getX(), spawn.getZ(), 4));
        }, r -> {
            solving = false;
            progress = -1;
            if (r == null) return;
            low = r.low;
            full = r.full;
            spots = r.spots;
            dirty = true;
            if (full == null) return;
            LOG.info("Seed {}", full);
            status = "Sid topildi";
            ArmyHub.say("Dunyo sidi topildi: " + full);
            SeedMap.Spot s = nearest("strongholds", spawn.getX(), spawn.getZ());
            if (s != null) ArmyHub.say("Eng yaqin stronghold (End portali): " + s.x() + ", " + s.z());
        });
    }

    // ---- foydalanish ----

    /** Shu turdagi eng yaqin hisoblangan joy yoki null. */
    SeedMap.Spot nearest(String kind, double x, double z) {
        return spots.stream().filter(s -> s.kind().equals(kind)).min(Comparator.comparingDouble(s -> s.far(x, z))).orElse(null);
    }

    /** Netherdagi eng yaqin qal'aning chunki (pastki 48 bit yetarli); sid noma'lum bo'lsa null. */
    BlockPos fortress(BlockPos from, java.util.function.Predicate<BlockPos> ok) {
        if (low == null) return null;
        BlockPos best = null;
        int rx = Math.floorDiv(from.getX() >> 4, Kind.FORTRESS.spacing), rz = Math.floorDiv(from.getZ() >> 4, Kind.FORTRESS.spacing);
        for (int x = rx - 3; x <= rx + 3; x++) {
            for (int z = rz - 3; z <= rz + 3; z++) {
                int[] c = SeedCracker.place(low, Kind.FORTRESS, x, z);
                BlockPos p = new BlockPos(c[0] * 16 + 11, 64, c[1] * 16 + 11);
                if (SeedCracker.fortress(low, c[0], c[1]) && ok.test(p) && (best == null || p.distSqr(from) < best.distSqr(from))) best = p;
            }
        }
        return best;
    }

    private final java.util.Map<Long, List<BlockPos>> inner = new java.util.HashMap<>();

    /** Strongholdning portal xonasi yoki qal'aning spawnerlari: ichki reja uchun sidning pastki 48 biti yetarli. */
    List<BlockPos> rooms(BlockPos structure, boolean fortress) {
        if (low == null || map == null) return List.of();
        net.minecraft.world.level.ChunkPos c = new net.minecraft.world.level.ChunkPos(structure);
        return inner.computeIfAbsent(c.toLong() ^ low ^ (fortress ? 1L << 62 : 0), k -> {
            try {
                return map.rooms(full != null ? full : low, c, fortress);
            } catch (RuntimeException e) {
                LOG.warn("No plan for the structure at {}", c, e);
                return List.of();
            }
        });
    }

    /** To'liq sid topilgan bo'lsa, eng yaqin strongholdning joyi (ender ko'zi uchadigan nuqta). */
    BlockPos stronghold(double x, double z, java.util.function.Predicate<BlockPos> ok) {
        if (full == null) return null;
        return spots.stream().filter(s -> s.kind().equals("strongholds")).sorted(Comparator.comparingDouble(s -> s.far(x, z))).map(s -> new BlockPos(s.x(), 64, s.z())).filter(ok).findFirst().orElse(null);
    }

    /** Eng yaqin tekshirilmagan joy, boshqa birlik band qilmagan. */
    Suspect open(String id, ResourceKey<Level> dim, double x, double z, double range, long tick) {
        Suspect best = null;
        for (Suspect s : suspects) {
            if (s.closed || s.dim != dim || s.far(x, z) > range || !s.claimed.isEmpty() && !s.claimed.equals(id) && tick - s.claimedAt < 200) continue;
            if (best == null || s.far(x, z) < best.far(x, z)) best = s;
        }
        return best;
    }

    JsonObject json(double x, double z) {
        JsonObject o = new JsonObject();
        o.addProperty("status", status);
        o.addProperty("percent", percent());
        o.addProperty("progress", progress);
        if (full != null) o.addProperty("seed", full.toString());
        JsonArray a = new JsonArray();
        for (Relic r : relics) {
            JsonObject j = new JsonObject();
            j.addProperty("t", r.clue.kind().title);
            j.addProperty("x", r.x());
            j.addProperty("z", r.z());
            j.addProperty("n", r.nether());
            j.addProperty("by", r.by);
            if (r.wrong[0]) j.addProperty("bad", true);
            a.add(j);
        }
        o.add("relics", a);
        o.addProperty("biomes", biomes.size());
        o.addProperty("open", suspects.stream().filter(s -> !s.closed).count());
        JsonArray p = new JsonArray();
        for (SeedMap.Spot s : spots) {
            JsonObject j = new JsonObject();
            j.addProperty("k", s.kind());
            j.addProperty("t", SeedMap.title(s.kind()));
            j.addProperty("x", s.x());
            j.addProperty("z", s.z());
            j.addProperty("n", s.nether());
            p.add(j);
        }
        o.add("spots", p);
        return o;
    }
}
