package dev.visudo.client.modules;

import dev.visudo.core.OreCatalog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Looks for ores in the chunks the game already loaded. The world is read one 16-block piece at a time, a few pieces per
 * tick, going round the player. A piece whose block list says it cannot hold any wanted ore is skipped without reading a
 * single block, so even a big radius costs a fraction of a millisecond per tick. It reads only what the client has
 * received; nothing is asked from the server. The ore finder and the X-ray module each own one.
 */
final class OreScan {
    private static final int NO_ORE = -1;
    private static final long BUDGET_NANOS = 1_200_000L; // most time one tick may spend scanning

    private final int maxFinds;
    private final Map<Block, Integer> kindOf = new IdentityHashMap<>();
    /** What each 16x16x16 piece of the world held the last time it was looked at (only pieces that hold wanted ores). */
    private final Map<Long, List<OreFinderModule.Find>> bySection = new HashMap<>();
    private final boolean[] want = new boolean[OreCatalog.Kind.values().length];
    private ClientLevel lastLevel;
    private int cursor, merge;
    private volatile List<OreFinderModule.Find> finds = List.of();

    OreScan(int maxFinds) {
        this.maxFinds = maxFinds;
    }

    void want(OreCatalog.Kind k, boolean on) {
        want[k.ordinal()] = on;
    }

    /** The finds near the player, nearest first. */
    List<OreFinderModule.Find> finds() {
        return finds;
    }

    void clear() {
        bySection.clear();
        cursor = 0;
        merge = 0;
        finds = List.of();
    }

    private static long key(int sx, int sy, int sz) {
        return ((long) (sx & 0x3FFFFF) << 42) | ((long) (sz & 0x3FFFFF) << 20) | (sy & 0xFFFFF);
    }

    /** Call once per client tick. */
    void tick(int r) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (level != lastLevel) {
            bySection.clear();
            lastLevel = level;
            cursor = 0;
        }
        BlockPos c = mc.player.blockPosition();
        int rs = (r + 15) / 16, side = 2 * rs + 1, total = side * side * side;
        int csx = c.getX() >> 4, csy = c.getY() >> 4, csz = c.getZ() >> 4;
        long end = System.nanoTime() + BUDGET_NANOS;
        int minY = level.getMinSectionY(), maxY = level.getMaxSectionY();
        for (int n = 0; n < 64 && System.nanoTime() < end; n++) {
            int i = cursor++ % total;
            int sx = csx + i % side - rs, sy = csy + (i / side) % side - rs, sz = csz + i / (side * side) - rs;
            if (sy < minY || sy > maxY) continue;
            scanSection(level, sx, sy, sz);
        }
        if (cursor >= total * 4) cursor %= total;
        if (--merge <= 0) {
            merge = 20;
            finds = merged(c, r, csx, csy, csz, rs);
        }
    }

    private void scanSection(ClientLevel level, int sx, int sy, int sz) {
        long k = key(sx, sy, sz);
        LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
        if (chunk == null) {
            bySection.remove(k);
            return;
        }
        LevelChunkSection[] sections = chunk.getSections();
        int idx = level.getSectionIndexFromSectionY(sy);
        if (idx < 0 || idx >= sections.length) return;
        LevelChunkSection sec = sections[idx];
        if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(this::isWanted)) {
            bySection.remove(k);
            return;
        }
        List<OreFinderModule.Find> out = new ArrayList<>();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState st = sec.getBlockState(x, y, z);
                    if (st.isAir()) continue;
                    OreCatalog.Kind kind = kind(st.getBlock());
                    if (kind != null && want[kind.ordinal()]) out.add(new OreFinderModule.Find((sx << 4) + x, (sy << 4) + y, (sz << 4) + z, kind));
                }
            }
        }
        if (out.isEmpty()) bySection.remove(k);
        else bySection.put(k, out);
    }

    private boolean isWanted(BlockState st) {
        if (st.isAir()) return false;
        OreCatalog.Kind kind = kind(st.getBlock());
        return kind != null && want[kind.ordinal()];
    }

    private OreCatalog.Kind kind(Block b) {
        Integer cached = kindOf.get(b);
        if (cached == null) {
            OreCatalog.Kind k = OreCatalog.ofBlock(BuiltInRegistries.BLOCK.getKey(b).getPath());
            cached = k == null ? NO_ORE : k.ordinal();
            kindOf.put(b, cached);
        }
        return cached == NO_ORE ? null : OreCatalog.Kind.values()[cached];
    }

    /** The finds of all pieces near the player, nearest first; pieces that fell out of range are forgotten. */
    private List<OreFinderModule.Find> merged(BlockPos c, int r, int csx, int csy, int csz, int rs) {
        List<OreFinderModule.Find> out = new ArrayList<>();
        double r2 = (double) r * r;
        for (java.util.Iterator<Map.Entry<Long, List<OreFinderModule.Find>>> it = bySection.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, List<OreFinderModule.Find>> en = it.next();
            List<OreFinderModule.Find> list = en.getValue();
            OreFinderModule.Find first = list.get(0);
            if (Math.abs((first.x() >> 4) - csx) > rs + 1 || Math.abs((first.y() >> 4) - csy) > rs + 1 || Math.abs((first.z() >> 4) - csz) > rs + 1) {
                it.remove();
                continue;
            }
            for (OreFinderModule.Find f : list) if (d2(f, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5) <= r2) out.add(f);
        }
        out.sort((a, b) -> Double.compare(d2(a, c.getX(), c.getY(), c.getZ()), d2(b, c.getX(), c.getY(), c.getZ())));
        return out.size() > maxFinds ? new ArrayList<>(out.subList(0, maxFinds)) : out;
    }

    static double d2(OreFinderModule.Find f, double px, double py, double pz) {
        double dx = f.x() + 0.5 - px, dy = f.y() + 0.5 - py, dz = f.z() + 0.5 - pz;
        return dx * dx + dy * dy + dz * dz;
    }
}
