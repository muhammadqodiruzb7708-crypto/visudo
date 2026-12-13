package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import dev.visudo.core.OreCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;

/**
 * Digs the blocks around you, nearest first, one block at a time with the normal dig speed of your tool (the game's own
 * dig steps are used, so the server sees ordinary digging). For single-player and your own server.
 */
public final class NukerModule extends Module {
    private final DoubleSetting radius = add(new DoubleSetting("radius", "Qazish masofasi (blok); qo'l yetadigan masofadan oshmaydi.", 3.0, 1.0, 5.0));
    private final BoolSetting keepFloor = add(new BoolSetting("keep-floor", "Oyoq ostidagi va undan pastdagi bloklarga tegmaydi.", true));
    private final BoolSetting safe = add(new BoolSetting("safe", "Sandiq, pech, tabelka kabi maxsus bloklarga tegmaydi.", true));
    private final BoolSetting oresOnly = add(new BoolSetting("ores-only", "Faqat rudalarni qazadi.", false));
    private BlockPos current;

    public NukerModule() {
        super("nuker", "Atrofdagi bloklarni birin-ketin o'zi qazib chiqadi.", Category.WORLD);
    }

    @Override
    protected void onDisable() {
        current = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
    }

    private boolean allowed(ClientLevel level, LocalPlayer p, BlockPos pos, double maxSq) {
        if (!Breaking.breakable(level, pos) || Breaking.distSq(p, pos) > maxSq) return false;
        if (keepFloor.get() && pos.getY() < p.getBlockY()) return false;
        if (safe.get() && level.getBlockEntity(pos) != null) return false;
        if (oresOnly.get() && OreCatalog.ofBlock(BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath()) == null) return false;
        return true;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null || mc.screen != null) return;
        double r = Math.min(radius.get(), Breaking.reach(p));
        double maxSq = r * r;
        if (current != null && !allowed(level, p, current, maxSq + 0.5)) current = null;
        if (current == null) {
            BlockPos base = p.blockPosition();
            int n = (int) Math.ceil(r);
            double best = Double.MAX_VALUE;
            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            for (int dx = -n; dx <= n; dx++) {
                for (int dy = -n; dy <= n + 1; dy++) {
                    for (int dz = -n; dz <= n; dz++) {
                        pos.set(base.getX() + dx, base.getY() + dy, base.getZ() + dz);
                        if (!allowed(level, p, pos, maxSq)) continue;
                        double d = Breaking.distSq(p, pos);
                        if (d < best) {
                            best = d;
                            current = pos.immutable();
                        }
                    }
                }
            }
        }
        if (current != null) Breaking.dig(mc, current);
    }
}
