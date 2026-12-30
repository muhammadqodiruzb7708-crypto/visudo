package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.chunk.LevelChunk;

/** Frames around chests, furnaces, spawners, pots and other containers in the loaded chunks, through walls. */
public final class StorageEspModule extends Module implements BoxModule {
    private static final int MAX = 200;
    private final IntSetting radius = add(new IntSetting("radius", "Necha chunk atrofida qidiriladi.", 4, 1, 8));
    private final BoolSetting chests = add(new BoolSetting("sandiqlar", "Sandiq, bochka, shulker.", true));
    private final BoolSetting furnaces = add(new BoolSetting("pechlar", "Pech, domna, tutatqich.", true));
    private final BoolSetting spawners = add(new BoolSetting("spawnerlar", "Spawner, trial spawner, vault.", true));
    private final BoolSetting pots = add(new BoolSetting("kuzalar", "Bezakli ko'zalar va shubhali qum/shag'al.", true));
    private final BoolSetting other = add(new BoolSetting("boshqalar", "Voronka, dispenser, dropper, damlash stoli.", true));
    private List<Frame> frames = List.of();
    private int wait;

    public StorageEspModule() {
        super("storage-esp", "Sandiq, pech, spawner, ko'za va boshqa idishlarni devor ortidan ko'rsatadi.", Category.RENDER);
    }

    @Override
    public List<Frame> frames() {
        return frames;
    }

    /** The frame colour of a block id, or 0 when it is not to be shown. */
    private int color(String path) {
        if (path.endsWith("chest") || path.equals("barrel") || path.endsWith("shulker_box")) return chests.get() ? 0xFFFFB02E : 0;
        if (path.equals("furnace") || path.equals("blast_furnace") || path.equals("smoker")) return furnaces.get() ? 0xFFB0B0B8 : 0;
        if (path.endsWith("spawner") || path.equals("vault")) return spawners.get() ? 0xFFFF4A4A : 0;
        if (path.equals("decorated_pot") || path.startsWith("suspicious_")) return pots.get() ? 0xFF4AE6C0 : 0;
        if (path.equals("hopper") || path.equals("dispenser") || path.equals("dropper") || path.equals("brewing_stand")) return other.get() ? 0xFF8A8AFF : 0;
        return 0;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || wait-- > 0) return;
        wait = 20;
        List<Frame> found = new ArrayList<>();
        int r = radius.get(), px = p.blockPosition().getX() >> 4, pz = p.blockPosition().getZ() >> 4;
        for (int x = px - r; x <= px + r; x++) {
            for (int z = pz - r; z <= pz + r; z++) {
                LevelChunk chunk = mc.level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (BlockPos at : chunk.getBlockEntities().keySet()) {
                    int c = color(BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(at).getBlock()).getPath());
                    if (c != 0) found.add(new Frame(at.immutable(), at.immutable(), c, -1));
                }
            }
        }
        found.sort(Comparator.comparingDouble(f -> f.a().distSqr(p.blockPosition())));
        frames = found.size() > MAX ? List.copyOf(found.subList(0, MAX)) : found;
    }

    @Override
    protected void onDisable() {
        frames = List.of();
    }
}
