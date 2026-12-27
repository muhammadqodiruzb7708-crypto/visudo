package dev.visudo.client.army;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Dunyodagi binoni {@code visudo/schematics} ga Sponge {@code .schem} (2-versiya) qilib saqlaydi va binoni o'zi topadi. */
public final class SchematicFile {
    public static final int MAX_EDGE = 128;
    private static final int MAX_FLOOD = 60_000;

    private SchematicFile() {
    }

    /** Ikki burchak orasini saqlaydi. Yer va o't-o'lan ham kiradi: kub ichida nima bo'lsa, shu. Saqlangan blok sonini qaytaradi. */
    public static int save(Level lv, BlockPos a, BlockPos b, String name) throws IOException {
        BlockPos min = BlockPos.min(a, b), max = BlockPos.max(a, b);
        int w = max.getX() - min.getX() + 1, h = max.getY() - min.getY() + 1, l = max.getZ() - min.getZ() + 1;
        if (w > MAX_EDGE || h > MAX_EDGE || l > MAX_EDGE) throw new IOException("kub juda katta: bir tomoni eng ko'pi " + MAX_EDGE + " blok");
        for (BlockPos p : new BlockPos[] {min, max, new BlockPos(min.getX(), min.getY(), max.getZ()), new BlockPos(max.getX(), min.getY(), min.getZ())}) {
            if (!lv.hasChunkAt(p)) throw new IOException("binoning bir qismi hali yuklanmagan, yaqinroq boring");
        }
        return write(path(name), w, h, l, (x, y, z) -> lv.getBlockState(min.offset(x, y, z)), (x, y, z) -> {
            BlockEntity be = lv.getBlockEntity(min.offset(x, y, z));
            return be == null ? null : be.saveWithFullMetadata(lv.registryAccess());
        });
    }

    interface Cells<T> {
        T at(int x, int y, int z);
    }

    /** Berilgan bloklarni faylga yozadi; bo'sh bo'lsa xato beradi. */
    static int write(Path file, int w, int h, int l, Cells<BlockState> states, Cells<CompoundTag> inside) throws IOException {
        Map<String, Integer> palette = new LinkedHashMap<>();
        palette.put("minecraft:air", 0);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        ListTag extras = new ListTag();
        int blocks = 0;
        for (int y = 0; y < h; y++) for (int z = 0; z < l; z++) for (int x = 0; x < w; x++) {
            BlockState st = states.at(x, y, z);
            String s = st.isAir() ? "minecraft:air" : BlockStateParser.serialize(st);
            if (!st.isAir()) blocks++;
            int id = palette.computeIfAbsent(s, k -> palette.size());
            while ((id & ~0x7F) != 0) {
                data.write(id & 0x7F | 0x80);
                id >>>= 7;
            }
            data.write(id);
            CompoundTag t = st.hasBlockEntity() ? inside.at(x, y, z) : null;
            if (t != null) {
                t.putString("Id", t.getStringOr("id", ""));
                for (String k : new String[] {"id", "x", "y", "z"}) t.remove(k);
                t.putIntArray("Pos", new int[] {x, y, z});
                extras.add(t);
            }
        }
        if (blocks == 0) throw new IOException("tanlangan joy bo'sh");
        CompoundTag names = new CompoundTag();
        palette.forEach(names::putInt);
        CompoundTag root = new CompoundTag();
        root.putInt("Version", 2);
        root.putInt("DataVersion", net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
        root.putShort("Width", (short) w);
        root.putShort("Height", (short) h);
        root.putShort("Length", (short) l);
        root.put("Palette", names);
        root.putInt("PaletteMax", palette.size());
        root.putByteArray("BlockData", data.toByteArray());
        root.put("BlockEntities", extras);
        CompoundTag outer = new CompoundTag();
        outer.put("Schematic", root);
        Files.createDirectories(Blueprints.dir());
        NbtIo.writeCompressed(outer, file);
        return blocks;
    }

    public static Path path(String name) {
        return Blueprints.dir().resolve(name.replaceAll("[^\\p{L}\\p{N} _.-]", "_") + ".schem");
    }

    /** Bo'sh nom: uy-1, uy-2, ... */
    public static String freeName(String base) {
        for (int i = 1; ; i++) if (!Files.exists(path(base + "-" + i))) return base + "-" + i;
    }

    /**
     * Qaralgan blokdan boshlab binoni topadi: bir-biriga tegib turgan, tabiiy bo'lmagan hamma bloklarni o'rab turgan kub.
     * Tabiiy blokka qaralgan bo'lsa null.
     */
    public static BlockPos[] detect(Level lv, BlockPos from) {
        BiPredicate<BlockPos, BlockState> built = (p, st) -> !st.isAir() && !natural(st);
        if (!built.test(from, lv.getBlockState(from))) return null;
        Set<BlockPos> seen = new HashSet<>();
        Deque<BlockPos> open = new ArrayDeque<>();
        open.add(from.immutable());
        seen.add(from.immutable());
        BlockPos min = from, max = from;
        while (!open.isEmpty() && seen.size() < MAX_FLOOD) {
            BlockPos c = open.poll();
            min = BlockPos.min(min, c);
            max = BlockPos.max(max, c);
            for (BlockPos n : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
                if (Math.abs(n.getX() - from.getX()) >= MAX_EDGE / 2 || Math.abs(n.getZ() - from.getZ()) >= MAX_EDGE / 2 || seen.contains(n)) continue;
                if (!lv.hasChunkAt(n) || !built.test(n, lv.getBlockState(n))) continue;
                BlockPos k = n.immutable();
                seen.add(k);
                open.add(k);
            }
        }
        return new BlockPos[] {min.immutable(), max.immutable()};
    }

    private static boolean natural(BlockState st) {
        return st.getBlock() instanceof LiquidBlock || st.is(BlockTags.DIRT) || st.is(BlockTags.SAND) || st.is(BlockTags.BASE_STONE_OVERWORLD)
            || st.is(BlockTags.BASE_STONE_NETHER) || st.is(BlockTags.REPLACEABLE) || st.is(BlockTags.FLOWERS) || st.is(BlockTags.COAL_ORES) || st.is(BlockTags.IRON_ORES)
            || (st.is(BlockTags.LEAVES) && !st.getValue(BlockStateProperties.PERSISTENT)) || st.is(net.minecraft.world.level.block.Blocks.BEDROCK)
            || st.is(net.minecraft.world.level.block.Blocks.GRAVEL) || st.is(net.minecraft.world.level.block.Blocks.SNOW);
    }
}
