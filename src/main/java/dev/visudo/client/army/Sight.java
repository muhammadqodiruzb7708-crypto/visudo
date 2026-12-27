package dev.visudo.client.army;

import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * Botning ko'zi, qulog'i va xotirasi. Bot dunyoni faqat shu orqali biladi: ko'zidan har tomonga nur yuboradi, nur birinchi
 * shaffof bo'lmagan blokda to'xtaydi. Tosh ichidagi ruda, devor ortidagi xona yoki ko'rilmagan g'or unga noma'lum. Ko'rgan
 * narsasini (qaysi blok qayerda) eslab qoladi, shuning uchun bir marta ko'rgan rudasiga keyin qaytib kela oladi.
 */
final class Sight {
    /** Shuncha blokkacha narsani aniq ajratadi; qop-qorong'i joyda faqat yaqinini. */
    static final double FAR = 64, DIM = 20;
    /** Devor ortidagi mobning tovushi eshitiladigan masofa (o'yinda ham 16 blok). */
    static final double HEAR = 16;
    /** Suv orqali shuncha blokkacha ko'radi (o'yinchi ham okean tubini shuncha ko'radi). */
    private static final int MURK = 30;
    private static final int PER_BLOCK = 3000, CUBES = 400_000;

    /** Bitta olam haqida bilganlari. Kublar 4x4x4. */
    private static final class Place {
        final LongOpenHashSet seen = new LongOpenHashSet();
        /** Ochiq (havoli) kub va undagi bitta katak. */
        final Long2LongOpenHashMap open = new Long2LongOpenHashMap();
        final LongOpenHashSet done = new LongOpenHashSet(), been = new LongOpenHashSet();
        /** Blok -> uni ko'rgan kublari va o'sha kubdagi joyi. */
        final Map<Block, Long2LongOpenHashMap> marks = new HashMap<>();
    }

    private final Map<ResourceKey<Level>, Place> places = new HashMap<>();
    private long turn, lookedAt = -1, stood, stoodAt;

    // reader: bitta nur davomida qo'shni kataklar odatda bitta chunkda
    private LevelChunk chunk;
    private int chunkX = Integer.MIN_VALUE, chunkZ;

    private Place at(ServerLevel lv) {
        return places.computeIfAbsent(lv.dimension(), k -> new Place());
    }

    private static long cube(int x, int y, int z) {
        return BlockPos.asLong(x >> 2, y >> 2, z >> 2);
    }

    /** Nur o'tmaydigan blok. Shisha, panjara, o't va shunga o'xshashlar orqali narigi tomoni ko'rinadi. */
    static boolean opaque(BlockState s) {
        if (s.isAir()) return false;
        if (s.isSolidRender() || s.getFluidState().is(FluidTags.LAVA)) return true;
        Block b = s.getBlock();
        return b instanceof LeavesBlock || b instanceof StairBlock || b instanceof SlabBlock || b instanceof DoorBlock && !s.getValue(BlockStateProperties.OPEN);
    }

    private BlockState read(ServerLevel lv, int x, int y, int z) {
        int cx = x >> 4, cz = z >> 4;
        if (cx != chunkX || cz != chunkZ) {
            chunk = lv.getChunkSource().getChunkNow(cx, cz);
            chunkX = cx;
            chunkZ = cz;
        }
        if (chunk == null || y < lv.getMinY() || y >= lv.getMinY() + lv.getHeight()) return null;
        LevelChunkSection s = chunk.getSection(chunk.getSectionIndex(y));
        return s.hasOnlyAir() ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : s.getBlockState(x & 15, y & 15, z & 15);
    }

    // ---- qarash ----

    /** Atrofga qaraydi: {@code rays} ta nur, yo'nalishlari sferaga tekis tarqalgan va har safar boshqacha. Bir tickda bir marta. */
    void look(ServerLevel lv, net.minecraft.world.entity.player.Player m, int rays, double range, long now) {
        if (now == lookedAt) return;
        lookedAt = now;
        chunkX = Integer.MIN_VALUE;
        Place pl = at(lv);
        if (pl.seen.size() > CUBES) {
            pl.seen.clear();
            pl.open.clear();
            pl.done.clear();
            pl.been.clear();
        }
        Vec3 e = m.getEyePosition();
        int bx = m.getBlockX(), by = m.getBlockY(), bz = m.getBlockZ();
        for (int x = -3; x <= 3; x += 3) for (int y = -2; y <= 4; y += 3) for (int z = -3; z <= 3; z += 3) pl.seen.add(cube(bx + x, by + y, bz + z)); // paypaslab ham biladi
        pl.open.putIfAbsent(cube(bx, by, bz), BlockPos.asLong(bx, by, bz));
        if (now - stoodAt > 25) { // shu yerda bir soniyadan ko'p qarab turdi: ko'rmagani qolmadi
            if (stood == cube(bx, by, bz)) pl.done.add(stood);
            stood = cube(bx, by, bz);
            stoodAt = now;
        }
        for (int i = 0; i < rays; i++) {
            double a = frac(turn * 0.7548776662466927), b = frac(turn * 0.5698402909980532) * Math.PI * 2;
            turn++;
            double dy = 1 - 2 * a, h = Math.sqrt(1 - dy * dy);
            ray(lv, pl, e, h * Math.cos(b), dy, h * Math.sin(b), range);
        }
    }

    /** Yangi joyga yetib kelganda bir aylanib sinchiklab qaraydi. */
    void survey(ServerLevel lv, Bot m, long now) {
        lookedAt = -1;
        look(lv, m, 400, FAR, now);
    }

    private static double frac(double v) {
        return v - Math.floor(v);
    }

    private void ray(ServerLevel lv, Place pl, Vec3 e, double dx, double dy, double dz, double range) {
        int x = (int) Math.floor(e.x), y = (int) Math.floor(e.y), z = (int) Math.floor(e.z);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = 1 / Math.abs(dx), iy = 1 / Math.abs(dy), iz = 1 / Math.abs(dz);
        double tx = (dx > 0 ? x + 1 - e.x : e.x - x) * ix, ty = (dy > 0 ? y + 1 - e.y : e.y - y) * iy, tz = (dz > 0 ? z + 1 - e.z : e.z - z) * iz;
        long last = Long.MIN_VALUE;
        int murk = 0;
        for (double t = 0; t < range; ) {
            BlockState s = read(lv, x, y, z);
            if (s == null) return;
            long c = cube(x, y, z);
            if (c != last) {
                pl.seen.add(c);
                last = c;
            }
            if (!s.isAir()) {
                note(pl, s.getBlock(), c, x, y, z, s);
                if (opaque(s)) return;
                if (!s.getFluidState().isEmpty() && ++murk > MURK) return; // suv ichi xira
            } else if (!pl.open.containsKey(c)) {
                pl.open.put(c, BlockPos.asLong(x, y, z));
            }
            if (tx < ty && tx < tz) {
                t = tx;
                tx += ix;
                x += sx;
            } else if (ty < tz) {
                t = ty;
                ty += iy;
                y += sy;
            } else {
                t = tz;
                tz += iz;
                z += sz;
            }
        }
    }

    private static void note(Place pl, Block b, long c, int x, int y, int z, BlockState s) {
        if (!s.getFluidState().isEmpty() && !s.getFluidState().isSource()) return; // oqayotgan suv yoki lava emas, manbasi kerak
        Long2LongOpenHashMap m = pl.marks.computeIfAbsent(b, k -> new Long2LongOpenHashMap());
        if (m.size() >= PER_BLOCK && !m.containsKey(c)) m.clear(); // juda ko'p uchraydigan blok: yaqindagisi qayta to'ladi
        m.put(c, BlockPos.asLong(x, y, z));
    }

    /** Shu katak atrofini ko'rganmi (yerdan tepadagi ochiq joy hammaga ko'rinadi). */
    boolean knows(ServerLevel lv, int x, int y, int z) {
        Place p = places.get(lv.dimension());
        return p == null || p.seen.contains(cube(x, y, z));
    }

    /** Shu blokni ko'rgan joylari (har 4x4x4 kubdan bittasi). */
    void each(ServerLevel lv, Block b, java.util.function.LongConsumer c) {
        Long2LongOpenHashMap m = at(lv).marks.get(b);
        if (m != null) for (long p : m.values()) c.accept(p);
    }

    /** Shu turdagi blokni hech ko'rganmi. */
    boolean met(ServerLevel lv, Predicate<Block> want) {
        for (Map.Entry<Block, Long2LongOpenHashMap> e : at(lv).marks.entrySet()) if (!e.getValue().isEmpty() && want.test(e.getKey())) return true;
        return false;
    }

    /** Ilgari ko'rgan eng yaqin mos blok. Yo'qolib qolganlari xotiradan o'chiriladi. */
    BlockPos recall(ServerLevel lv, BlockPos from, Predicate<BlockState> want, Predicate<BlockPos> ok, double range) {
        BlockPos best = null;
        double near = range * range;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (Map.Entry<Block, Long2LongOpenHashMap> e : at(lv).marks.entrySet()) {
            if (!want.test(e.getKey().defaultBlockState())) continue;
            for (var it = e.getValue().long2LongEntrySet().iterator(); it.hasNext(); ) {
                Long2LongMap.Entry k = it.next();
                p.set(k.getLongValue());
                double dx = p.getX() - from.getX(), dy = p.getY() - from.getY(), dz = p.getZ() - from.getZ(), d = dx * dx + dz * dz + 2 * dy * dy;
                if (d >= near) continue;
                if (lv.hasChunkAt(p) && !want.test(lv.getBlockState(p))) {
                    it.remove();
                    continue;
                }
                if (!ok.test(p)) continue;
                near = d;
                best = p.immutable();
            }
        }
        return best;
    }

    // ---- aniq narsani izlash ----

    /** Ko'zidan shu blokning biror yuzigacha to'siq yo'qmi. */
    boolean sees(ServerLevel lv, Vec3 e, BlockPos p, double range) {
        double cx = p.getX() + 0.5, cy = p.getY() + 0.5, cz = p.getZ() + 0.5;
        double dx = cx - e.x, dy = cy - e.y, dz = cz - e.z, d = dx * dx + dy * dy + dz * dz;
        if (d > range * range) return false;
        if (d < 4) return true;
        chunkX = Integer.MIN_VALUE;
        for (Direction f : Direction.values()) {
            if (f.getStepX() * dx + f.getStepY() * dy + f.getStepZ() * dz > -0.45) continue; // bu yuzi orqa tomonda
            BlockPos q = p.relative(f);
            BlockState s = read(lv, q.getX(), q.getY(), q.getZ());
            if (s == null || opaque(s) || d > DIM * DIM && s.getFluidState().isEmpty() && lv.getMaxLocalRawBrightness(q) == 0) continue;
            for (int k = 0; k < 3; k++) { // yuzning o'rtasi va ikki chekkasi
                double u = k == 0 ? 0 : k == 1 ? 0.35 : -0.35;
                double ax = cx + f.getStepX() * 0.51 + (f.getStepX() == 0 ? u : 0), ay = cy + f.getStepY() * 0.51 + (f.getStepY() == 0 ? u : 0), az = cz + f.getStepZ() * 0.51 + (f.getStepZ() == 0 ? u : 0);
                if (clear(lv, e, ax, ay, az, p)) return true;
            }
        }
        return false;
    }

    private boolean clear(ServerLevel lv, Vec3 e, double ax, double ay, double az, BlockPos to) {
        double dx = ax - e.x, dy = ay - e.y, dz = az - e.z, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= len;
        dy /= len;
        dz /= len;
        int x = (int) Math.floor(e.x), y = (int) Math.floor(e.y), z = (int) Math.floor(e.z);
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        double ix = 1 / Math.abs(dx), iy = 1 / Math.abs(dy), iz = 1 / Math.abs(dz);
        double tx = (dx > 0 ? x + 1 - e.x : e.x - x) * ix, ty = (dy > 0 ? y + 1 - e.y : e.y - y) * iy, tz = (dz > 0 ? z + 1 - e.z : e.z - z) * iz;
        int murk = 0;
        for (double t = 0; t < len; ) {
            if (x == to.getX() && y == to.getY() && z == to.getZ()) return true;
            BlockState s = read(lv, x, y, z);
            if (s == null || t > 0 && opaque(s)) return false;
            if (!s.getFluidState().isEmpty() && ++murk > MURK) return false;
            if (tx < ty && tx < tz) {
                t = tx;
                tx += ix;
                x += sx;
            } else if (ty < tz) {
                t = ty;
                ty += iy;
                y += sy;
            } else {
                t = tz;
                tz += iz;
                z += sz;
            }
        }
        return true;
    }

    private record Piece(LevelChunkSection sec, int x, int y, int z, double near) {
    }

    private record Spot(BlockPos at, double score) {
    }

    /**
     * Hozir ko'zi bilan ko'rib turgan eng yaqin mos blok. Avval nomzodlar olinadi, keyin har biriga ko'z bilan qaraladi: orada
     * to'siq bo'lsa, u yo'qdek. {@code cost} - nomzodga qo'shiladigan narx (cheksiz - yaramaydi).
     */
    BlockPos find(ServerLevel lv, net.minecraft.world.entity.player.Player m, double reach, Predicate<BlockState> want, ToDoubleFunction<BlockPos> cost) {
        BlockPos me = m.blockPosition();
        int chunks = (int) Math.ceil(reach / 16);
        List<Piece> pieces = new ArrayList<>();
        for (int cx = (me.getX() >> 4) - chunks; cx <= (me.getX() >> 4) + chunks; cx++) {
            for (int cz = (me.getZ() >> 4) - chunks; cz <= (me.getZ() >> 4) + chunks; cz++) {
                LevelChunk ch = lv.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                LevelChunkSection[] secs = ch.getSections();
                for (int i = 0; i < secs.length; i++) {
                    int y = (lv.getMinSectionY() + i) << 4;
                    double dx = gap(me.getX(), cx << 4), dy = gap(me.getY(), y), dz = gap(me.getZ(), cz << 4);
                    if (dx * dx + dy * dy + dz * dz > reach * reach || secs[i] == null || secs[i].hasOnlyAir() || !secs[i].maybeHas(want)) continue;
                    pieces.add(new Piece(secs[i], cx << 4, y, cz << 4, dx * dx + dz * dz + 2 * dy * dy));
                }
            }
        }
        pieces.sort(Comparator.comparingDouble(Piece::near));
        Vec3 e = m.getEyePosition();
        BlockPos best = null;
        double score = Double.MAX_VALUE;
        int looks = 90;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        List<Spot> spots = new ArrayList<>();
        for (Piece pc : pieces) {
            if (pc.near >= score || looks <= 0) break; // bundan keyingi bo'laklarda yaqinrog'i bo'lishi mumkin emas
            spots.clear();
            for (int i = 0; i < 4096; i++) {
                int x = i & 15, z = i >> 4 & 15, y = i >> 8;
                if (!want.test(pc.sec.getBlockState(x, y, z))) continue;
                p.set(pc.x + x, pc.y + y, pc.z + z);
                double dx = p.getX() - me.getX(), dy = p.getY() - me.getY(), dz = p.getZ() - me.getZ(), d = dx * dx + dz * dz + 2 * dy * dy;
                if (d >= score || !faces(lv, p)) continue;
                d += cost.applyAsDouble(p);
                if (d < score) spots.add(new Spot(p.immutable(), d));
            }
            spots.sort(Comparator.comparingDouble(Spot::score));
            for (Spot s : spots) {
                if (s.score >= score || looks-- <= 0) break;
                if (!sees(lv, e, s.at, reach)) continue;
                score = s.score;
                best = s.at;
                break;
            }
        }
        return best;
    }

    /** Biror yuzi ochiq (tosh ichiga ko'milmagan). */
    private static boolean faces(ServerLevel lv, BlockPos p) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        for (Direction d : Direction.values()) {
            q.setWithOffset(p, d);
            if (lv.hasChunkAt(q) && !opaque(lv.getBlockState(q))) return true;
        }
        return false;
    }

    private static int gap(int me, int from) {
        return me < from ? from - me : me > from + 15 ? me - from - 15 : 0;
    }

    // ---- ko'rilmagan joylar ----

    /**
     * Ko'rilgan ochiq joyning chekkasi: turib bo'ladigan, narigi yog'i hali ko'rilmagan katak. {@code score} - narxi, eng kichigi
     * tanlanadi (cheksiz - yaramaydi). Hammasi ko'rilgan bo'lsa null.
     */
    BlockPos edge(ServerLevel lv, Bot m, int radius, ToDoubleFunction<BlockPos> score) {
        Place pl = at(lv);
        int r = radius >> 2, cx = m.getBlockX() >> 2, cy = m.getBlockY() >> 2, cz = m.getBlockZ() >> 2;
        BlockPos best = null;
        double low = Double.MAX_VALUE;
        for (int x = cx - r; x <= cx + r; x++) {
            for (int y = Math.max(cy - r, lv.getMinY() >> 2); y <= cy + r; y++) {
                for (int z = cz - r; z <= cz + r; z++) {
                    long k = BlockPos.asLong(x, y, z);
                    if (!pl.open.containsKey(k) || pl.done.contains(k)) continue;
                    int dark = 0;
                    if (!pl.seen.contains(BlockPos.asLong(x + 1, y, z))) dark++;
                    if (!pl.seen.contains(BlockPos.asLong(x - 1, y, z))) dark++;
                    if (!pl.seen.contains(BlockPos.asLong(x, y, z + 1))) dark++;
                    if (!pl.seen.contains(BlockPos.asLong(x, y, z - 1))) dark++;
                    if (dark == 0) continue;
                    BlockPos f = floor(lv, BlockPos.of(pl.open.get(k)));
                    if (f == null) {
                        pl.done.add(k);
                        continue;
                    }
                    if (f.distManhattan(m.blockPosition()) < 4) continue;
                    double s = score.applyAsDouble(f);
                    if (s >= low) continue;
                    low = s;
                    best = f;
                }
            }
        }
        return best;
    }

    /** Shu katakdan pastga birinchi turish joyi (lava va suv emas). */
    private static BlockPos floor(ServerLevel lv, BlockPos p) {
        for (int i = 0; i < 12; i++, p = p.below()) {
            if (!lv.hasChunkAt(p) || !lv.getFluidState(p).isEmpty()) return null;
            if (Delver.open(lv, p) && !Delver.open(lv, p.below())) return Delver.open(lv, p.above()) ? p : null;
        }
        return null;
    }

    /** Bu joyga allaqachon borgan (yoki borib bo'lmasligini bilgan). */
    boolean been(ServerLevel lv, BlockPos p) {
        return at(lv).been.contains(cube(p.getX(), p.getY(), p.getZ()));
    }

    /** Shu yerga bordi yoki borib bo'lmadi: chekka sifatida qayta tanlanmaydi. */
    void visited(ServerLevel lv, BlockPos p, int r) {
        Place pl = at(lv);
        for (int x = -r; x <= r; x += 4) {
            for (int y = -4; y <= 12; y += 4) {
                for (int z = -r; z <= r; z += 4) {
                    pl.done.add(cube(p.getX() + x, p.getY() + y, p.getZ() + z));
                    pl.been.add(cube(p.getX() + x, p.getY() + y, p.getZ() + z));
                }
            }
        }
    }

    // ---- jonzotlar ----

    /** Bot shu jonzotni sezadimi: ko'rib turibdi, hozirgina tovushini eshitdi yoki qo'l yetgudek yonida. */
    static boolean notices(Bot m, LivingEntity e, double range) {
        double d = e.distanceToSqr(m);
        if (d > range * range) return false;
        return d <= 9 || m.hears(e) || m.hasLineOfSight(e);
    }
}
