package dev.visudo.client.army;

import dev.visudo.core.SeedCracker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;
import net.minecraft.world.level.levelgen.structure.structures.StrongholdPieces;

/**
 * Sidning pastki 48 biti ma'lum bo'lgach qolgan 16 bitini biomlardan topadi va butun xaritani chiqaradi: stronghold, qal'a,
 * qishloq. Dunyoning o'z sidi hech qachon o'qilmaydi: bu yerga faqat o'yin qoidalari (biomlar jadvali, inshootlar ro'yxati) va
 * botlar hisoblagan sid keladi.
 */
final class SeedMap {
    /** Ko'rilgan biom: botning o'zi turgan joy (o'yinchi F3 da ko'radigan yozuv). Joylar 4 blokli kataklarda. */
    record Sighting(int qx, int qy, int qz, String biome) {
    }

    /** Hisoblangan joy. */
    record Spot(String kind, boolean nether, int x, int z) {
        double far(double px, double pz) {
            return Math.hypot(x - px, z - pz);
        }
    }

    private final RegistryAccess registries;
    private final net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager files;
    private final net.minecraft.world.level.LevelHeightAccessor overHeight;
    private final NoiseBasedChunkGenerator overGen;
    private final BiomeSource over, hell;
    private final NoiseGeneratorSettings overRules, hellRules;

    private SeedMap(MinecraftServer s, NoiseBasedChunkGenerator a, NoiseBasedChunkGenerator b) {
        registries = s.registryAccess();
        files = s.getStructureManager();
        overGen = a;
        overHeight = net.minecraft.world.level.LevelHeightAccessor.create(s.overworld().getMinY(), s.overworld().getHeight());
        over = a.getBiomeSource();
        overRules = a.generatorSettings().value();
        hell = b == null ? null : b.getBiomeSource();
        hellRules = b == null ? null : b.generatorSettings().value();
    }

    /** Null - bu dunyo oddiy qoida bilan yaratilmagan (masalan, tekis dunyo). */
    static SeedMap of(MinecraftServer s) {
        ServerLevel n = s.getLevel(Level.NETHER);
        if (!(s.overworld().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator a)) return null;
        return new SeedMap(s, a, n != null && n.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator b ? b : null);
    }

    private RandomState rules(long seed, boolean nether) {
        return RandomState.create(nether ? hellRules : overRules, registries.lookupOrThrow(Registries.NOISE), seed);
    }

    // ---- yuqori 16 bit ----

    /** Shuncha biom ko'rilgandan keyin yuqori bitlarni izlash mumkin. */
    static final int ENOUGH = 16;

    private double score(long seed, List<Sighting> seen, double least) {
        Climate.Sampler c = rules(seed, false).sampler();
        int miss = 0, allowed = (int) (seen.size() * (1 - least));
        for (int i = 0; i < seen.size(); i++) {
            Sighting s = seen.get(i);
            if (over.getNoiseBiome(s.qx, s.qy, s.qz, c).unwrapKey().map(k -> k.identifier().getPath().equals(s.biome)).orElse(false)) continue;
            miss++;
            if (miss > allowed || miss > 3 + i / 4) return 0;
        }
        return 1.0 - (double) miss / seen.size();
    }

    /** O'yin yangi dunyoga sidni 48 bitli generatordan oladi: pastki 48 bitga mos keladigan bir-ikkita to'liq sid avval sinaladi. */
    static List<Long> likely(long low) {
        List<Long> out = new ArrayList<>();
        final long a = 0x5DEECE66DL, mask = (1L << 48) - 1, inv = 0xDFE05BCB1365L;
        long low32 = low & 0xffffffffL;
        for (long x = 0; x < 65536; x++) {
            long second = low32 << 16 | x, first = (second - 11) * inv & mask;
            long seed = ((long) (int) (first >>> 16) << 32) + (int) low32;
            if ((seed & mask) == low) out.add(seed);
        }
        out.add(low);
        out.add(low | 0xffffL << 48);
        return out;
    }

    /** To'liq sid yoki null. {@code seen} - har xil joydagi biomlar. */
    Long upper(long low, List<Sighting> seen, int threads, BooleanSupplier stop) {
        List<Sighting> order = mixed(seen);
        for (long s : likely(low)) if (score(s, order, 0.8) > 0) return s;
        Map<Long, Double> good = new HashMap<>();
        AtomicInteger next = new AtomicInteger();
        Runnable job = () -> {
            for (int hi; (hi = next.getAndIncrement()) < 65536 && !stop.getAsBoolean(); ) {
                long s = low | (long) hi << 48;
                double v = score(s, order, 0.75);
                if (v > 0) synchronized (good) {
                    good.put(s, v);
                }
            }
        };
        List<Thread> pool = new ArrayList<>();
        for (int i = 1; i < threads; i++) {
            Thread t = new Thread(job, "visudo-biome-" + i);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
            pool.add(t);
        }
        job.run();
        try {
            for (Thread t : pool) t.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<Map.Entry<Long, Double>> l = new ArrayList<>(good.entrySet());
        l.sort(Map.Entry.<Long, Double>comparingByValue().reversed());
        if (l.isEmpty() || l.size() > 1 && l.get(1).getValue() > l.get(0).getValue() - 0.08) return null; // ikkitasi teng: ko'proq biom kerak
        return l.get(0).getKey();
    }

    /** Turli biomlar oldinda: noto'g'ri sid birinchi bir necha qadamdayoq tushib qoladi. */
    private static List<Sighting> mixed(List<Sighting> seen) {
        Map<String, Integer> n = new HashMap<>();
        List<double[]> keys = new ArrayList<>();
        for (int i = 0; i < seen.size(); i++) keys.add(new double[] {n.merge(seen.get(i).biome, 1, Integer::sum), i});
        keys.sort(Comparator.<double[]>comparingDouble(k -> k[0]).thenComparingDouble(k -> k[1]));
        List<Sighting> out = new ArrayList<>();
        for (double[] k : keys) out.add(seen.get((int) k[1]));
        return out;
    }

    // ---- xarita ----

    private final Map<String, ChunkGeneratorStructureState> states = new java.util.concurrent.ConcurrentHashMap<>();

    /** Sid bo'yicha ({@code x}, {@code z}) atrofidagi joylar, yaqinidan boshlab; har turdan ko'pi bilan {@code each} ta. */
    List<Spot> spots(long seed, int x, int z, int each) {
        List<Spot> out = new ArrayList<>(level(seed, x, z, each, over, rules(seed, false), false));
        if (hell != null) out.addAll(level(seed, x / 8, z / 8, each, hell, rules(seed, true), true));
        return out;
    }

    private List<Spot> level(long seed, int x, int z, int each, BiomeSource biomes, RandomState rules, boolean nether) {
        HolderLookup<StructureSet> sets = registries.lookupOrThrow(Registries.STRUCTURE_SET);
        // stronghold halqalari uzoq hisoblanadi: bir sid uchun bir marta
        ChunkGeneratorStructureState st = states.computeIfAbsent(seed + (nether ? "n" : ""), k -> ChunkGeneratorStructureState.createForNormal(rules, seed, biomes, sets));
        List<Spot> all = new ArrayList<>();
        for (Holder<StructureSet> h : st.possibleStructureSets()) {
            StructureSet set = h.value();
            String name = h.unwrapKey().map(k -> k.identifier().getPath()).orElse("?");
            List<Spot> mine = new ArrayList<>();
            if (set.placement() instanceof ConcentricRingsStructurePlacement rings) {
                List<ChunkPos> l = st.getRingPositionsFor(rings);
                if (l != null) for (ChunkPos c : l) mine.add(new Spot(name, nether, c.getMinBlockX(), c.getMinBlockZ()));
            } else if (set.placement() instanceof RandomSpreadStructurePlacement p && p.spacing() > 4) {
                int rx = Math.floorDiv(x >> 4, p.spacing()), rz = Math.floorDiv(z >> 4, p.spacing()), r = Math.max(2, 160 / p.spacing());
                for (int i = rx - r; i <= rx + r; i++) {
                    for (int k = rz - r; k <= rz + r; k++) {
                        ChunkPos c = p.getPotentialStructureChunk(seed, i * p.spacing(), k * p.spacing());
                        if (!p.isStructureChunk(st, c.x, c.z)) continue;
                        String what = name;
                        if (name.equals("nether_complexes")) {
                            what = SeedCracker.fortress(seed, c.x, c.z) ? "fortress" : "bastion";
                        } else {
                            if (nether) continue; // Netherda faqat qal'a va bastion kerak
                        }
                        mine.add(new Spot(what, nether, c.getMiddleBlockX(), c.getMiddleBlockZ()));
                    }
                }
            }
            mine.sort(Comparator.comparingDouble(s -> s.far(x, z)));
            Map<String, Integer> n = new HashMap<>();
            for (Spot s : mine) {
                if (n.getOrDefault(s.kind, 0) >= each || !nether && set.placement() instanceof RandomSpreadStructurePlacement && !stands(set, seed, new ChunkPos(s.x >> 4, s.z >> 4), rules)) continue;
                n.merge(s.kind, 1, Integer::sum);
                all.add(s);
            }
        }
        return all;
    }

    // ---- inshoot ichidagi xonalar ----

    /**
     * Inshootning ichki rejasi ham siddan kelib chiqadi: strongholdning portal xonasi (ramkalar yonida turadigan joy) yoki qal'aning
     * blaze spawnerlari. {@code c} - inshoot boshlangan chunk.
     */
    List<BlockPos> rooms(long seed, ChunkPos c, boolean fortress) {
        List<BlockPos> out = new ArrayList<>();
        for (Holder.Reference<net.minecraft.world.level.levelgen.structure.Structure> h : registries.lookupOrThrow(Registries.STRUCTURE).listElements().toList()) {
            if (!h.key().identifier().getPath().equals(fortress ? "fortress" : "stronghold")) continue;
            var start = h.value().generate(h, fortress ? Level.NETHER : Level.OVERWORLD, registries, overGen, over, rules(seed, false), files, seed, c, 0, overHeight, b -> true);
            for (StructurePiece p : start.getPieces()) {
                if (fortress && p instanceof NetherFortressPieces.MonsterThrone) out.add(inside(p, 3, 5, 5));
                if (!fortress && p instanceof StrongholdPieces.PortalRoom) out.add(inside(p, 2, 1, 7));
            }
        }
        return out;
    }

    /** Xonaning o'z o'lchovidagi katak dunyoda qayerda: xona to'rt tomonga burilgan bo'lishi mumkin. */
    private static BlockPos inside(StructurePiece p, int x, int y, int z) {
        BoundingBox b = p.getBoundingBox();
        return switch (p.getOrientation() == null ? Direction.SOUTH : p.getOrientation()) {
            case NORTH -> new BlockPos(b.minX() + x, b.minY() + y, b.maxZ() - z);
            case WEST -> new BlockPos(b.maxX() - z, b.minY() + y, b.minZ() + x);
            case EAST -> new BlockPos(b.minX() + z, b.minY() + y, b.minZ() + x);
            default -> new BlockPos(b.minX() + x, b.minY() + y, b.minZ() + z);
        };
    }

    /** O'yin qoidasi bo'yicha inshoot shu yerda haqiqatan turadimi (biomi va yer balandligi mosmi). */
    private boolean stands(StructureSet set, long seed, ChunkPos c, RandomState rules) {
        for (StructureSet.StructureSelectionEntry e : set.structures()) {
            Holder<net.minecraft.world.level.levelgen.structure.Structure> h = e.structure();
            Holder<Biome> b = over.getNoiseBiome(QuartPos.fromBlock(c.getMiddleBlockX()), 16, QuartPos.fromBlock(c.getMiddleBlockZ()), rules.sampler());
            boolean deep = h.value().step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_STRUCTURES || h.value().step() == net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_DECORATION;
            if (!deep && !h.value().biomes().contains(b)) continue;
            try {
                if (h.value().generate(h, Level.OVERWORLD, registries, overGen, over, rules, files, seed, c, 0, overHeight, h.value().biomes()::contains).isValid()) return true;
            } catch (RuntimeException x) {
                return false;
            }
        }
        return false;
    }

    static String title(String kind) {
        return switch (kind) {
            case "strongholds" -> "Stronghold (End portali)";
            case "fortress" -> "Nether qal'asi";
            case "bastion" -> "Bastion";
            case "villages" -> "Qishloq";
            case "shipwrecks" -> "Cho'kkan kema";
            case "ocean_ruins" -> "Suv osti xarobasi";
            case "ocean_monuments" -> "Okean ibodatxonasi";
            case "desert_pyramids" -> "Cho'l piramidasi";
            case "jungle_temples" -> "O'rmon ibodatxonasi";
            case "igloos" -> "Iglu";
            case "swamp_huts" -> "Jodugar uyi";
            case "pillager_outposts" -> "Bosqinchilar minorasi";
            case "ruined_portals" -> "Vayrona portal";
            case "woodland_mansions" -> "O'rmon qasri";
            case "ancient_cities" -> "Qadimiy shahar";
            case "trial_chambers" -> "Sinov xonalari";
            case "trail_ruins" -> "Yo'l xarobalari";
            default -> kind;
        };
    }
}
