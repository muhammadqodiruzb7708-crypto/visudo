package dev.visudo.client.modules;

import dev.visudo.core.Bearing;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.OreCatalog;
import dev.visudo.menu.CompassBar;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Looks for ores around the player once a second and lists the nearest ones on a card and on the compass bar. It does
 * not draw anything through walls and it only reads what the game already loaded. For single-player and your own server.
 */
public final class OreFinderModule extends Module {
    public record Find(int x, int y, int z, OreCatalog.Kind kind) {
    }

    private static final int MAX_FINDS = 600;
    private static final int NO_ORE = -1;
    private static final long BUDGET_NANOS = 1_200_000L; // most time one tick may spend scanning
    private static volatile List<Find> finds = List.of();

    private final IntSetting radius = add(new IntSetting("radius", "Qidiruv masofasi (blok).", 32, 8, 64));
    private final BoolSetting card = add(new BoolSetting("card", "Ekranda ro'yxat kartasini ko'rsatadi.", true));
    private final BoolSetting compass = add(new BoolSetting("compass", "Kompas panelida belgilarni ko'rsatadi.", true));
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_RIGHT, Corners.ALL));
    private final EnumMap<OreCatalog.Kind, BoolSetting> kinds = new EnumMap<>(OreCatalog.Kind.class);
    private final Map<Block, Integer> kindOf = new IdentityHashMap<>();
    /** What each 16x16x16 piece of the world held the last time it was looked at (only pieces that hold wanted ores). */
    private final Map<Long, List<Find>> bySection = new HashMap<>();
    private boolean[] want = new boolean[OreCatalog.Kind.values().length];
    private ClientLevel lastLevel;
    private int cursor, merge;

    public OreFinderModule() {
        super("ore-finder", "Atrofdagi rudalarni topib, ro'yxat va kompasda ko'rsatadi.", Category.WORLD);
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) {
            boolean on = k != OreCatalog.Kind.COAL && k != OreCatalog.Kind.COPPER && k != OreCatalog.Kind.QUARTZ;
            kinds.put(k, add(new BoolSetting(k.id, k.title + " rudasini qidiradi.", on)));
        }
    }

    public String corner() {
        return corner.get();
    }

    public boolean showCard() {
        return card.get();
    }

    public boolean showCompass() {
        return compass.get();
    }

    @Override
    protected void onEnable() {
        bySection.clear();
        cursor = 0;
        merge = 0;
    }

    @Override
    protected void onDisable() {
        finds = List.of();
        bySection.clear();
    }

    private static long key(int sx, int sy, int sz) {
        return ((long) (sx & 0x3FFFFF) << 42) | ((long) (sz & 0x3FFFFF) << 20) | (sy & 0xFFFFF);
    }

    /**
     * The world is looked at one 16-block piece at a time, a few pieces per tick, going round the player. A piece whose
     * block list says it cannot hold any wanted ore is skipped without reading a single block, so even a big radius
     * costs a fraction of a millisecond per tick (the old version read every block in the cube once a second).
     */
    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        if (level != lastLevel) {
            bySection.clear();
            lastLevel = level;
            cursor = 0;
        }
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) want[k.ordinal()] = kinds.get(k).get();
        BlockPos c = mc.player.blockPosition();
        int r = radius.get();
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
        List<Find> out = new ArrayList<>();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState st = sec.getBlockState(x, y, z);
                    if (st.isAir()) continue;
                    OreCatalog.Kind kind = kind(st.getBlock());
                    if (kind != null && want[kind.ordinal()]) out.add(new Find((sx << 4) + x, (sy << 4) + y, (sz << 4) + z, kind));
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
    private List<Find> merged(BlockPos c, int r, int csx, int csy, int csz, int rs) {
        List<Find> out = new ArrayList<>();
        double r2 = (double) r * r;
        for (java.util.Iterator<Map.Entry<Long, List<Find>>> it = bySection.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Long, List<Find>> en = it.next();
            List<Find> list = en.getValue();
            Find first = list.get(0);
            if (Math.abs((first.x() >> 4) - csx) > rs + 1 || Math.abs((first.y() >> 4) - csy) > rs + 1 || Math.abs((first.z() >> 4) - csz) > rs + 1) {
                it.remove();
                continue;
            }
            for (Find f : list) if (d2(f, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5) <= r2) out.add(f);
        }
        out.sort((a, b) -> Double.compare(d2(a, c.getX(), c.getY(), c.getZ()), d2(b, c.getX(), c.getY(), c.getZ())));
        return out.size() > MAX_FINDS ? new ArrayList<>(out.subList(0, MAX_FINDS)) : out;
    }

    private static double d2(Find f, double px, double py, double pz) {
        double dx = f.x() + 0.5 - px, dy = f.y() + 0.5 - py, dz = f.z() + 0.5 - pz;
        return dx * dx + dy * dy + dz * dz;
    }

    /** The nearest find of each kind, for the player's current position. */
    private Map<OreCatalog.Kind, Find> nearest(double px, double py, double pz, Map<OreCatalog.Kind, Integer> counts) {
        Map<OreCatalog.Kind, Find> best = new EnumMap<>(OreCatalog.Kind.class);
        for (Find f : finds) {
            counts.merge(f.kind(), 1, Integer::sum);
            Find b = best.get(f.kind());
            if (b == null || d2(f, px, py, pz) < d2(b, px, py, pz)) best.put(f.kind(), f);
        }
        return best;
    }

    /** Rows of the card: one per kind that was found, nearest kind first. */
    public List<HudCard.Row> rows(double px, double py, double pz, double yaw) {
        Map<OreCatalog.Kind, Integer> counts = new EnumMap<>(OreCatalog.Kind.class);
        Map<OreCatalog.Kind, Find> best = nearest(px, py, pz, counts);
        List<OreCatalog.Kind> order = new ArrayList<>(best.keySet());
        order.sort((a, b) -> Double.compare(d2(best.get(a), px, py, pz), d2(best.get(b), px, py, pz)));
        List<HudCard.Row> rows = new ArrayList<>();
        for (OreCatalog.Kind k : order) {
            if (rows.size() >= 6) break;
            Find f = best.get(k);
            String where = Bearing.describe(f.x() + 0.5 - px, f.y() + 0.5 - py, f.z() + 0.5 - pz, yaw);
            rows.add(new HudCard.Row(k.title + " ×" + counts.get(k), where, k.color));
        }
        if (rows.isEmpty()) rows.add(new HudCard.Row("Hech narsa", "topilmadi", 0));
        return rows;
    }

    /** Adds one compass marker per kind of ore that was found. */
    public void markers(List<CompassBar.Marker> out, double px, double py, double pz, double yaw) {
        Map<OreCatalog.Kind, Integer> counts = new EnumMap<>(OreCatalog.Kind.class);
        for (Map.Entry<OreCatalog.Kind, Find> e : nearest(px, py, pz, counts).entrySet()) {
            Find f = e.getValue();
            double dx = f.x() + 0.5 - px, dz = f.z() + 0.5 - pz;
            double rel = Bearing.relative(Bearing.yawTo(dx, dz), yaw);
            out.add(new CompassBar.Marker(rel, e.getKey().title, e.getKey().color));
        }
    }
}
