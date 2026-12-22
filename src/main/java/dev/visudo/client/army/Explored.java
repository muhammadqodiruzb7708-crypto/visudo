package dev.visudo.client.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.visudo.army.ColumnCodec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The part of the world the army has seen, kept for the web page. Every unit (and the owner) reveals the chunks around it;
 * the page shows only revealed chunks, so the map grows as the units explore. Each chunk keeps, for its 16x16 columns, the
 * height of the top block, which block that is, which block lies under it, and how deep the water is; and every block that
 * can be seen from outside (a block with an open side), down to the ground and along cliffs and trees, as a block state number
 * (see {@link ColumnCodec}), so that the page can draw the real blocks. A chunk is looked at
 * again now and then so that changes (a house being built) show up. Only chunks that are already loaded are read: the
 * map never makes the game load or generate anything.
 */
final class Explored {
    static final int NONE = Short.MIN_VALUE;
    private static final int RESAMPLE_TICKS = 160;
    private static final int PAGE = 36;
    private static final int PAGE_BYTES = 600_000;
    private static final int MAX_BLOCKS = 14000;
    private static final int MAX_STATES = 6000;
    private static final int MAX_CHUNKS = 4000;

    static final class Chunk {
        final int cx, cz;
        final short[] h = new short[256], g = new short[256];
        final byte[] t = new byte[256], u = new byte[256], w = new byte[256];
        byte[] blocks = new byte[0];
        final int[] tint = new int[3];
        int ver;
        long seen;

        Chunk(int cx, int cz) {
            this.cx = cx;
            this.cz = cz;
        }
    }

    private final Map<Long, Chunk> chunks = new HashMap<>();
    private final List<String> names = new ArrayList<>();
    private final List<Integer> colors = new ArrayList<>();
    private final Map<String, Integer> ids = new HashMap<>();
    private final List<String> spal = new ArrayList<>();
    private final Map<BlockState, Integer> stateIds = new IdentityHashMap<>();
    private final BitSet opaque = new BitSet();
    private int ver, epoch = 1;
    private Object dimension;

    private static long key(int cx, int cz) {
        return ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
    }

    synchronized int ver() {
        return ver;
    }

    synchronized int epoch() {
        return epoch;
    }

    synchronized int chunkCount() {
        return chunks.size();
    }

    synchronized void reset() {
        chunks.clear();
        names.clear();
        colors.clear();
        ids.clear();
        spal.clear();
        stateIds.clear();
        opaque.clear();
        ver++;
        epoch++;
        dimension = null;
    }

    private int idOf(ServerLevel lv, BlockPos p, BlockState st) {
        String name = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
        Integer i = ids.get(name);
        if (i != null) return i;
        if (names.size() >= 250) return 1;
        i = names.size();
        names.add(name);
        colors.add(st.getMapColor(lv, p).col);
        ids.put(name, i);
        return i;
    }

    /**
     * Reveals the chunks around the given points (x, z, radius in chunks) and looks at some of them. At most
     * {@code budget} chunks are read per call, new ones and nearer ones first.
     */
    synchronized void update(ServerLevel lv, List<double[]> sources, long tick, int budget) {
        if (dimension != null && dimension != lv.dimension()) reset();
        dimension = lv.dimension();
        Map<Long, Double> want = new HashMap<>();
        for (double[] s : sources) {
            int cx = Math.floorDiv((int) Math.floor(s[0]), 16), cz = Math.floorDiv((int) Math.floor(s[1]), 16);
            int r = (int) s[2];
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    double d = dx * dx + dz * dz;
                    if (d > r * r + 1) continue;
                    long k = key(cx + dx, cz + dz);
                    Chunk have = chunks.get(k);
                    if (have != null && tick - have.seen < RESAMPLE_TICKS) continue;
                    double prio = (have == null ? 0 : 1000) + d;
                    Double old = want.get(k);
                    if (old == null || prio < old) want.put(k, prio);
                }
            }
        }
        if (want.isEmpty()) return;
        List<Map.Entry<Long, Double>> order = new ArrayList<>(want.entrySet());
        order.sort(Map.Entry.comparingByValue());
        int done = 0;
        for (Map.Entry<Long, Double> e : order) {
            if (done >= budget) break;
            int cx = (int) (e.getKey() >> 32), cz = (int) (long) e.getKey();
            if (sample(lv, cx, cz, tick)) done++;
        }
    }

    private int stateId(BlockState st) {
        Integer have = stateIds.get(st);
        if (have != null) return have;
        if (spal.size() >= MAX_STATES) return 0;
        String t = st.toString();
        int close = t.indexOf('}');
        String props = close >= 0 && close + 1 < t.length() && t.charAt(close + 1) == '[' ? t.substring(close + 1) : "";
        int id = spal.size();
        spal.add(BuiltInRegistries.BLOCK.getKey(st.getBlock()) + props);
        stateIds.put(st, id);
        if (st.isSolidRender() || st.is(BlockTags.LEAVES)) opaque.set(id);
        return id;
    }

    private static BlockState stateAt(LevelChunk[] nb, int cx, int cz, int x, int y, int z, BlockPos.MutableBlockPos p) {
        int dx = (x >> 4) - cx, dz = (z >> 4) - cz;
        LevelChunk c = nb[(dz + 1) * 3 + dx + 1];
        if (c == null) return null;
        return c.getBlockState(p.set(x, y, z));
    }

    private boolean sample(ServerLevel lv, int cx, int cz, long tick) {
        LevelChunk chunk = lv.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) return false;
        long k = key(cx, cz);
        Chunk c = chunks.get(k);
        boolean fresh = c == null;
        if (fresh) {
            if (chunks.size() >= MAX_CHUNKS) return false;
            c = new Chunk(cx, cz);
        }
        LevelChunk[] nb = new LevelChunk[9];
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                nb[(dz + 1) * 3 + dx + 1] = dx == 0 && dz == 0 ? chunk : lv.getChunkSource().getChunkNow(cx + dx, cz + dz);
            }
        }
        short[] h = new short[256], g = new short[256];
        byte[] t = new byte[256], u = new byte[256], w = new byte[256];
        int[] top = new int[256], gnd = new int[256];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minY = lv.getMinY();
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = (cx << 4) + dx, z = (cz << 4) + dz, i = dz * 16 + dx;
                int tp = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                if (tp < minY) {
                    h[i] = NONE;
                    g[i] = NONE;
                    top[i] = minY - 1;
                    gnd[i] = minY - 1;
                    continue;
                }
                p.set(x, tp, z);
                BlockState st = lv.getBlockState(p);
                h[i] = (short) tp;
                top[i] = tp;
                t[i] = (byte) idOf(lv, p, st);
                boolean water = !st.getFluidState().isEmpty() && st.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
                if (water) {
                    int floor = Math.max(minY, lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1);
                    w[i] = (byte) Math.max(0, Math.min(63, tp - floor));
                    p.set(x, floor, z);
                    u[i] = (byte) idOf(lv, p, lv.getBlockState(p));
                    gnd[i] = floor;
                } else {
                    gnd[i] = Math.max(minY, Math.min(tp, lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1));
                    if (tp - 1 >= minY) {
                        p.set(x, tp - 1, z);
                        u[i] = (byte) idOf(lv, p, lv.getBlockState(p));
                    } else {
                        u[i] = t[i];
                    }
                }
                g[i] = (short) gnd[i];
            }
        }
        // the visible blocks: from the top of each column down to (a little under) the lowest neighbouring ground
        ColumnCodec.Encoder enc = new ColumnCodec.Encoder();
        int[] ys = new int[Math.max(64, lv.getHeight() + 8)], ss = new int[ys.length];
        int budget = MAX_BLOCKS;
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int i = dz * 16 + dx;
                int tp = top[i];
                if (tp < minY || budget <= 0) {
                    enc.column(Math.max(tp, minY), ys, ss, 0);
                    continue;
                }
                int x = (cx << 4) + dx, z = (cz << 4) + dz;
                int low = gnd[i];
                int[][] around = {{dx + 1, dz}, {dx - 1, dz}, {dx, dz + 1}, {dx, dz - 1}};
                for (int[] a : around) {
                    int gv;
                    if (a[0] >= 0 && a[0] < 16 && a[1] >= 0 && a[1] < 16) {
                        gv = gnd[a[1] * 16 + a[0]];
                    } else {
                        LevelChunk n = nb[((a[1] >> 4) + 1) * 3 + (a[0] >> 4) + 1];
                        gv = n == null ? gnd[i] : n.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, a[0] & 15, a[1] & 15) - 1;
                    }
                    if (gv + 1 < low) low = gv + 1;
                }
                low = Math.max(minY, Math.min(low, gnd[i]) - 1);
                int n = 0;
                for (int y = tp; y >= low; y--) {
                    BlockState st = chunk.getBlockState(p.set(x, y, z));
                    if (st.isAir()) continue;
                    boolean wat = st.is(Blocks.WATER);
                    if (wat) {
                        BlockState up = chunk.getBlockState(p.set(x, y + 1, z));
                        if (up.is(Blocks.WATER)) continue;
                    } else {
                        boolean open = false;
                        for (int d = 0; d < 6 && !open; d++) {
                            int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0), ny = y + (d == 2 ? 1 : d == 3 ? -1 : 0), nz = z + (d == 4 ? 1 : d == 5 ? -1 : 0);
                            BlockState o = stateAt(nb, cx, cz, nx, ny, nz, p);
                            if (o == null) continue;
                            if (o.isAir()) {
                                open = true;
                            } else {
                                int oid = stateId(o);
                                if (!opaque.get(oid)) open = true;
                            }
                        }
                        if (!open) continue;
                    }
                    ys[n] = y;
                    ss[n] = stateId(st);
                    n++;
                    if (--budget <= 0) break;
                }
                enc.column(tp, ys, ss, n);
            }
        }
        byte[] blocks = enc.finish();
        int[] tint = new int[3];
        try {
            Biome bi = lv.getBiome(p.set((cx << 4) + 8, Math.max(minY, top[136]), (cz << 4) + 8)).value();
            tint[0] = bi.getGrassColor((cx << 4) + 8, (cz << 4) + 8) & 0xFFFFFF;
            tint[1] = bi.getFoliageColor() & 0xFFFFFF;
            tint[2] = bi.getWaterColor() & 0xFFFFFF;
        } catch (RuntimeException e) {
            tint[0] = 0x91BD59;
            tint[1] = 0x77AB2F;
            tint[2] = 0x3F76E4;
        }
        c.seen = tick;
        if (fresh || !Arrays.equals(c.h, h) || !Arrays.equals(c.t, t) || !Arrays.equals(c.u, u) || !Arrays.equals(c.w, w)
            || !Arrays.equals(c.g, g) || !Arrays.equals(c.blocks, blocks)) {
            System.arraycopy(h, 0, c.h, 0, 256);
            System.arraycopy(g, 0, c.g, 0, 256);
            System.arraycopy(t, 0, c.t, 0, 256);
            System.arraycopy(u, 0, c.u, 0, 256);
            System.arraycopy(w, 0, c.w, 0, 256);
            c.blocks = blocks;
            System.arraycopy(tint, 0, c.tint, 0, 3);
            c.ver = ++ver;
            chunks.put(k, c);
        }
        return true;
    }

    /**
     * The page asks for what changed after version {@code known}. A page that still has an older world (another epoch)
     * gets everything. At most {@link #PAGE} chunks come at a time, oldest change first; "more" says to ask again.
     * Returns null when there is nothing new.
     */
    synchronized String json(int known, int palKnown, int clientEpoch) {
        return json(known, palKnown, clientEpoch, 0);
    }

    synchronized String json(int known, int palKnown, int clientEpoch, int stateKnown) {
        if (clientEpoch != epoch) {
            known = -1;
            palKnown = 0;
            stateKnown = 0;
        }
        List<Chunk> news = new ArrayList<>();
        for (Chunk c : chunks.values()) if (c.ver > known) news.add(c);
        if (news.isEmpty() && palKnown >= names.size() && stateKnown >= spal.size() && clientEpoch == epoch) return null;
        news.sort((a, b) -> Integer.compare(a.ver, b.ver));
        boolean more = news.size() > PAGE;
        if (more) news = news.subList(0, PAGE);
        int bytes = 0, keep = 0;
        for (Chunk nc : news) {
            bytes += nc.blocks.length * 4 / 3 + 2200;
            if (keep > 0 && bytes > PAGE_BYTES) {
                more = true;
                break;
            }
            keep++;
        }
        if (keep < news.size()) news = news.subList(0, keep);
        int last = news.isEmpty() ? Math.max(known, 0) : news.get(news.size() - 1).ver;
        JsonObject o = new JsonObject();
        o.addProperty("ver", more ? last : Math.max(last, ver));
        o.addProperty("epoch", epoch);
        o.addProperty("more", more);
        o.addProperty("palFrom", Math.min(palKnown, names.size()));
        JsonArray pal = new JsonArray();
        for (int i = Math.min(palKnown, names.size()); i < names.size(); i++) {
            JsonArray e = new JsonArray();
            e.add(names.get(i));
            e.add(colors.get(i));
            pal.add(e);
        }
        o.add("pal", pal);
        int sFrom = Math.min(stateKnown, spal.size());
        o.addProperty("sFrom", sFrom);
        JsonArray sp = new JsonArray();
        for (int i = sFrom; i < spal.size(); i++) sp.add(spal.get(i));
        o.add("spal", sp);
        JsonArray arr = new JsonArray();
        Base64.Encoder b64 = Base64.getEncoder();
        for (Chunk c : news) {
            JsonObject j = new JsonObject();
            j.addProperty("x", c.cx);
            j.addProperty("z", c.cz);
            byte[] hb = new byte[512];
            for (int i = 0; i < 256; i++) {
                hb[i * 2] = (byte) (c.h[i] >> 8);
                hb[i * 2 + 1] = (byte) c.h[i];
            }
            j.addProperty("h", b64.encodeToString(hb));
            byte[] gb = new byte[512];
            for (int i = 0; i < 256; i++) {
                gb[i * 2] = (byte) (c.g[i] >> 8);
                gb[i * 2 + 1] = (byte) c.g[i];
            }
            j.addProperty("g", b64.encodeToString(gb));
            j.addProperty("b", b64.encodeToString(c.blocks));
            JsonArray tc = new JsonArray();
            for (int v : c.tint) tc.add(v);
            j.add("tc", tc);
            j.addProperty("t", b64.encodeToString(c.t));
            j.addProperty("u", b64.encodeToString(c.u));
            j.addProperty("w", b64.encodeToString(c.w));
            arr.add(j);
        }
        o.add("chunks", arr);
        return o.toString();
    }
}
