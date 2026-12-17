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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** What the web page and the wand get to see: a copy of the army's state that other threads may read. */
final class Snapshots {
    private Snapshots() {
    }

    /** Unit and enemy positions for picking with the wand (client thread). */
    record Snap(String[] unitIds, double[][] unitPts, String[] enemyIds, String[] enemyTypes, double[][] enemyPts) {
        static final Snap EMPTY = new Snap(new String[0], new double[0][], new String[0], new String[0], new double[0][]);
    }

    record MapData(int ver, int x0, int z0, String json, byte[] data, int[] pal) {
    }

    static final int MAP_SIZE = 128;

    static double r1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /** Living monsters near the owner. */
    static List<LivingEntity> enemies(ServerLevel lv, ServerPlayer owner) {
        AABB box = owner.getBoundingBox().inflate(64);
        List<LivingEntity> all = lv.getEntitiesOfClass(LivingEntity.class, box, e -> Units.isEnemy(e, dev.visudo.army.Role.ARCHER));
        return all.size() > 64 ? new ArrayList<>(all.subList(0, 64)) : all;
    }

    static String typeKey(LivingEntity e) {
        return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }

    // ---- map ----

    /** Samples the loaded surface around (cx, cz). Returns null when nothing changed since {@code prev}. */
    static MapData sampleMap(ServerLevel lv, int cx, int cz, MapData prev) {
        int half = MAP_SIZE / 2;
        int x0 = cx - half, z0 = cz - half;
        byte[] data = new byte[MAP_SIZE * MAP_SIZE];
        Map<Integer, Integer> index = new HashMap<>();
        List<Integer> pal = new ArrayList<>();
        pal.add(0x0b0b10);
        index.put(0x0b0b10, 0);
        int[] heights = new int[MAP_SIZE];
        Arrays.fill(heights, Integer.MIN_VALUE);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dz = 0; dz < MAP_SIZE; dz++) {
            for (int dx = 0; dx < MAP_SIZE; dx++) {
                int x = x0 + dx, z = z0 + dz;
                p.set(x, 0, z);
                if (!lv.hasChunkAt(p)) {
                    heights[dx] = Integer.MIN_VALUE;
                    continue;
                }
                int top = lv.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
                p.set(x, top, z);
                BlockState st = lv.getBlockState(p);
                int rgb = st.getMapColor(lv, p).col;
                boolean water = !st.getFluidState().isEmpty();
                double shade = 1.0;
                if (!water && heights[dx] != Integer.MIN_VALUE) shade = top > heights[dx] ? 1.12 : top < heights[dx] ? 0.86 : 1.0;
                heights[dx] = top;
                int r = Math.min(255, (int) (((rgb >> 16) & 255) * shade));
                int g = Math.min(255, (int) (((rgb >> 8) & 255) * shade));
                int b = Math.min(255, (int) ((rgb & 255) * shade));
                int c = (r << 16) | (g << 8) | b;
                Integer i = index.get(c);
                if (i == null) {
                    if (pal.size() >= 255) {
                        i = 1;
                    } else {
                        i = pal.size();
                        pal.add(c);
                        index.put(c, i);
                    }
                }
                data[dz * MAP_SIZE + dx] = (byte) (int) i;
            }
        }
        int[] palette = pal.stream().mapToInt(Integer::intValue).toArray();
        if (prev != null && prev.x0() == x0 && prev.z0() == z0 && Arrays.equals(prev.data(), data) && Arrays.equals(prev.pal(), palette)) return null;
        int ver = prev == null ? 1 : prev.ver() + 1;
        JsonObject o = new JsonObject();
        o.addProperty("ver", ver);
        o.addProperty("x0", x0);
        o.addProperty("z0", z0);
        o.addProperty("w", MAP_SIZE);
        JsonArray pa = new JsonArray();
        for (int c : palette) pa.add(c);
        o.add("pal", pa);
        o.addProperty("data", Base64.getEncoder().encodeToString(data));
        return new MapData(ver, x0, z0, o.toString(), data, palette);
    }
}
