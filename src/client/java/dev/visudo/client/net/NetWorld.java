package dev.visudo.client.net;

import dev.visudo.core.Pathfinder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Tarmoq boti ko'rayotgan dunyo: server yuborgan chunklardagi bloklar. */
final class NetWorld implements BlockGetter {
    private final Map<Long, LevelChunkSection[]> chunks = new HashMap<>();
    private final PalettedContainerFactory factory;
    final int minY, height;

    NetWorld(RegistryAccess registries, int minY, int height) {
        this.factory = PalettedContainerFactory.create(registries);
        this.minY = minY;
        this.height = height;
    }

    void load(int x, int z, ClientboundLevelChunkPacketData data) {
        FriendlyByteBuf buf = data.getReadBuffer();
        LevelChunkSection[] secs = new LevelChunkSection[getSectionsCount()];
        for (int i = 0; i < secs.length; i++) {
            secs[i] = new LevelChunkSection(factory);
            secs[i].read(buf);
        }
        chunks.put(ChunkPos.asLong(x, z), secs);
    }

    void forget(ChunkPos p) {
        chunks.remove(p.toLong());
    }

    boolean loaded(int x, int z) {
        return chunks.containsKey(ChunkPos.asLong(x >> 4, z >> 4));
    }

    void set(BlockPos p, BlockState st) {
        LevelChunkSection[] c = chunks.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
        if (c != null && !isOutsideBuildHeight(p)) c[getSectionIndex(p.getY())].setBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15, st, false);
    }

    /** Eng yaqin mos blok ({@code ok} dan o'tgan), {@code chunkRadius} chunk ichida; yo'q bo'lsa null. */
    BlockPos nearest(double x, double y, double z, int chunkRadius, Predicate<BlockState> want, Predicate<BlockPos> ok) {
        int cx = (int) Math.floor(x) >> 4, cz = (int) Math.floor(z) >> 4;
        // eng yaqin nomzodlar: ko'rinishini tekshirish qimmat, shuning uchun u faqat shularga, yaqinidan boshlab qilinadi
        PriorityQueue<Near> near = new PriorityQueue<>((a, b) -> Double.compare(b.score, a.score));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(), q = new BlockPos.MutableBlockPos();
        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                LevelChunkSection[] c = chunks.get(ChunkPos.asLong(cx + dx, cz + dz));
                if (c == null) continue;
                for (int s = 0; s < c.length; s++) {
                    if (c[s].hasOnlyAir() || !c[s].maybeHas(want)) continue;
                    int by = getSectionYFromSectionIndex(s) << 4;
                    for (int i = 0; i < 4096; i++) {
                        int lx = i & 15, lz = i >> 4 & 15, ly = i >> 8;
                        if (!want.test(c[s].getBlockState(lx, ly, lz))) continue;
                        p.set((cx + dx << 4) + lx, by + ly, (cz + dz << 4) + lz);
                        double ddy = p.getY() - y, d = p.distToCenterSqr(x, p.getY() + 0.5, z) + 3 * ddy * ddy;
                        if (near.size() >= NEAR && d >= near.peek().score || buried(p, q)) continue;
                        near.add(new Near(p.immutable(), d));
                        if (near.size() > NEAR) near.poll();
                    }
                }
            }
        }
        List<Near> sorted = new ArrayList<>(near);
        sorted.sort(Comparator.comparingDouble(Near::score));
        for (Near n : sorted) if (ok.test(n.at)) return n.at;
        return null;
    }

    private static final int NEAR = 256;

    private record Near(BlockPos at, double score) {
    }

    private boolean buried(BlockPos p, BlockPos.MutableBlockPos q) {
        for (Direction d : Direction.values()) if (!getBlockState(q.setWithOffset(p, d)).isSolidRender()) return false;
        return true;
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return null;
    }

    @Override
    public BlockState getBlockState(BlockPos p) {
        LevelChunkSection[] c = chunks.get(ChunkPos.asLong(p.getX() >> 4, p.getZ() >> 4));
        if (c == null || isOutsideBuildHeight(p)) return Blocks.AIR.defaultBlockState();
        return c[getSectionIndex(p.getY())].getBlockState(p.getX() & 15, p.getY() & 15, p.getZ() & 15);
    }

    @Override
    public FluidState getFluidState(BlockPos p) {
        return getBlockState(p).getFluidState();
    }

    @Override
    public int getHeight() {
        return height;
    }

    @Override
    public int getMinY() {
        return minY;
    }

    static boolean openable(BlockState s) {
        return s.is(BlockTags.FENCE_GATES) || s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock d && d.type().canOpenByHand(); // yog'och va mis eshiklar
    }

    /** Yo'l qidiruvchi uchun ko'rinish; bitta qidiruvga bitta nusxa. */
    static final class Terrain implements Pathfinder.Terrain {
        private static final byte SOLID = 1, AVOID = 2, FLOOR = 4, WET = 8, CLIMB = 16;
        private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        private final NetWorld w;
        private final Map<Long, Byte> cache = new HashMap<>();
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        Terrain(NetWorld w) {
            this.w = w;
        }

        private static boolean harmful(BlockState s) {
            return s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SWEET_BERRY_BUSH)
                || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE) || s.is(Blocks.WITHER_ROSE)
                || s.is(Blocks.POINTED_DRIPSTONE) || s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL);
        }

        private byte look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            Byte have = cache.get(k);
            if (have != null) return have;
            byte v;
            pos.set(x, y, z);
            if (y < w.minY || !w.loaded(x, z)) {
                v = SOLID; // noma'lum joy devor hisoblanadi
            } else {
                BlockState s = w.getBlockState(pos);
                VoxelShape sh = s.getCollisionShape(w, pos);
                double top = sh.isEmpty() ? 0 : sh.max(Direction.Axis.Y);
                boolean climb = s.is(BlockTags.CLIMBABLE);
                boolean avoid = s.getFluidState().is(FluidTags.LAVA) || harmful(s);
                int f = 0;
                if (avoid) f |= AVOID;
                if (climb && !avoid) f |= CLIMB;
                if (!openable(s) && !climb && top > 0.6) f |= SOLID;
                if (!avoid && !climb && top > 0.05 && top <= 1.0001) f |= FLOOR;
                if (!avoid && s.getFluidState().is(FluidTags.WATER)) f |= WET;
                v = (byte) f;
            }
            cache.put(k, v);
            return v;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return (look(x, y, z) & SOLID) != 0;
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return (look(x, y, z) & AVOID) != 0;
        }

        @Override
        public boolean floor(int x, int y, int z) {
            return (look(x, y, z) & FLOOR) != 0;
        }

        @Override
        public double top(int x, int y, int z) {
            pos.set(x, y, z);
            VoxelShape sh = w.getBlockState(pos).getCollisionShape(w, pos);
            return sh.isEmpty() ? 1 : Math.min(1, sh.max(Direction.Axis.Y));
        }

        @Override
        public boolean wet(int x, int y, int z) {
            return (look(x, y, z) & WET) != 0;
        }

        @Override
        public boolean water(int x, int y, int z) {
            return (look(x, y, z) & WET) != 0;
        }

        @Override
        public boolean climbable(int x, int y, int z) {
            return (look(x, y, z) & CLIMB) != 0;
        }

        @Override
        public double extra(int x, int y, int z) {
            return (look(x, y, z) & WET) != 0 ? 1.2 : 0;
        }

        @Override
        public double penalty(int x, int y, int z) {
            double cost = 0;
            for (int[] d : SIDES) if (((look(x + d[0], y, z + d[1]) | look(x + d[0], y - 1, z + d[1])) & AVOID) != 0) cost += 3;
            return cost;
        }

        @Override
        public int doorAxis(int x, int y, int z) {
            pos.set(x, y, z);
            if (!w.loaded(x, z)) return -1;
            BlockState s = w.getBlockState(pos);
            if (!openable(s) || !s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return -1;
            return s.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == Direction.Axis.X ? 0 : 1;
        }
    }
}
