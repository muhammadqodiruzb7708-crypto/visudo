package dev.visudo.client.army;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The part of the world the army has seen, kept for the web page. Every unit (and the owner) reveals the chunks around it;
 * the page shows only revealed chunks, so the map grows as the units explore. Each chunk keeps, for its 16x16 columns, the
 * height of the top block, which block that is, which block lies under it, and how deep the water is. A chunk is looked at
 * again now and then so that changes (a house being built) show up. Only chunks that are already loaded are read: the
 * map never makes the game load or generate anything.
 */
final class Explored {
    static final int NONE = Short.MIN_VALUE;
    private static final int RESAMPLE_TICKS = 160;
    private static final int PAGE = 36;
    private static final int MAX_CHUNKS = 4000;

    static final class Chunk {
        final int cx, cz;
        final short[] h = new short[256];
        final byte[] t = new byte[256], u = new byte[256], w = new byte[256];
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
        short[] h = new short[256];
        byte[] t = new byte[256], u = new byte[256], w = new byte[256];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int minY = lv.getMinY();
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = (cx << 4) + dx, z = (cz << 4) + dz, i = dz * 16 + dx;
                int top = lv.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
                if (top < minY) {
                    h[i] = NONE;
                    continue;
                }
                p.set(x, top, z);
                BlockState st = lv.getBlockState(p);
                h[i] = (short) top;
                t[i] = (byte) idOf(lv, p, st);
                boolean water = !st.getFluidState().isEmpty() && st.getFluidState().is(net.minecraft.tags.FluidTags.WATER);
                if (water) {
                    int floor = Math.max(minY, lv.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1);
                    w[i] = (byte) Math.max(0, Math.min(63, top - floor));
                    p.set(x, floor, z);
                    u[i] = (byte) idOf(lv, p, lv.getBlockState(p));
                } else if (top - 1 >= minY) {
                    p.set(x, top - 1, z);
                    u[i] = (byte) idOf(lv, p, lv.getBlockState(p));
                } else {
                    u[i] = t[i];
                }
            }
        }
        c.seen = tick;
        if (fresh || !Arrays.equals(c.h, h) || !Arrays.equals(c.t, t) || !Arrays.equals(c.u, u) || !Arrays.equals(c.w, w)) {
            System.arraycopy(h, 0, c.h, 0, 256);
            System.arraycopy(t, 0, c.t, 0, 256);
            System.arraycopy(u, 0, c.u, 0, 256);
            System.arraycopy(w, 0, c.w, 0, 256);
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
        if (clientEpoch != epoch) {
            known = -1;
            palKnown = 0;
        }
        List<Chunk> news = new ArrayList<>();
        for (Chunk c : chunks.values()) if (c.ver > known) news.add(c);
        if (news.isEmpty() && palKnown >= names.size() && clientEpoch == epoch) return null;
        news.sort((a, b) -> Integer.compare(a.ver, b.ver));
        boolean more = news.size() > PAGE;
        if (more) news = news.subList(0, PAGE);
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
            j.addProperty("t", b64.encodeToString(c.t));
            j.addProperty("u", b64.encodeToString(c.u));
            j.addProperty("w", b64.encodeToString(c.w));
            arr.add(j);
        }
        o.add("chunks", arr);
        return o.toString();
    }
}
