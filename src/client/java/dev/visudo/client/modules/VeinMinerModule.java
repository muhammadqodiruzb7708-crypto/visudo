package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.OreCatalog;
import dev.visudo.core.Vein;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Hold the dig button on an ore (or a tree trunk) and, once that block is gone, the rest of the same vein is dug too,
 * nearest first, while you keep holding the button. Uses ordinary dig steps.
 */
public final class VeinMinerModule extends Module {
    private static final String ORES = "Ma'dan", TREES = "Daraxt", BOTH = "Ikkalasi";
    private final ChoiceSetting target = add(new ChoiceSetting("target", "Nimani butunlay qazadi.", ORES, ORES, TREES, BOTH));
    private final IntSetting max = add(new IntSetting("max-blocks", "Bir marta eng ko'pi bilan nechta blok.", 32, 2, 128));
    private final BoolSetting toolSafe = add(new BoolSetting("tool-safe", "Asbob sinay deganda to'xtaydi.", true));
    private final ArrayDeque<BlockPos> queue = new ArrayDeque<>();
    private BlockPos lastLooked;
    private Block lastBlock;
    private BlockPos current;

    public VeinMinerModule() {
        super("vein-miner", "Rudani (yoki daraxtni) qazisangiz, tutashgan bo'laklarini ham qazadi.", Category.WORLD);
    }

    private boolean matches(Block b) {
        String path = BuiltInRegistries.BLOCK.getKey(b).getPath();
        boolean ore = OreCatalog.ofBlock(path) != null, log = OreCatalog.isLog(path);
        String t = target.get();
        return (ore && !t.equals(TREES)) || (log && !t.equals(ORES));
    }

    private void reset() {
        queue.clear();
        lastLooked = null;
        lastBlock = null;
        current = null;
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    private boolean toolAlmostBroken(LocalPlayer p) {
        ItemStack s = p.getMainHandItem();
        return s.isDamageableItem() && s.getDamageValue() >= s.getMaxDamage() - 2;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null) return;
        boolean holding = mc.screen == null && mc.options.keyAttack.isDown();
        if (!holding || (toolSafe.get() && toolAlmostBroken(p))) {
            if (!queue.isEmpty() || current != null) reset();
            if (!holding) lastLooked = null;
            return;
        }
        if (current == null && queue.isEmpty()) {
            // 1) remember the block the player is digging; 2) when it is gone, collect the vein around it
            if (lastLooked != null && lastBlock != null && level.getBlockState(lastLooked).isAir()) {
                final Block want = lastBlock;
                BlockPos origin = lastLooked;
                lastLooked = null;
                lastBlock = null;
                List<int[]> vein = Vein.find(origin.getX(), origin.getY(), origin.getZ(),
                    (x, y, z) -> level.getBlockState(new BlockPos(x, y, z)).getBlock() == want, max.get(), 8);
                for (int[] v : vein) queue.add(new BlockPos(v[0], v[1], v[2]));
                return;
            }
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
                Block b = level.getBlockState(hit.getBlockPos()).getBlock();
                if (matches(b)) {
                    lastLooked = hit.getBlockPos();
                    lastBlock = b;
                }
            }
            return;
        }
        double maxSq = Breaking.reach(p) * Breaking.reach(p);
        if (current != null && (!Breaking.breakable(level, current) || Breaking.distSq(p, current) > maxSq)) current = null;
        while (current == null && !queue.isEmpty()) {
            BlockPos next = queue.poll();
            if (Breaking.breakable(level, next) && Breaking.distSq(p, next) <= maxSq) current = next;
        }
        if (current != null) Breaking.dig(mc, current);
    }
}
