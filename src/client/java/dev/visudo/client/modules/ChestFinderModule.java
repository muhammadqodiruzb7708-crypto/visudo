package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Remembers what was in each chest and barrel opened while enabled. Holding an item marks the nearest remembered
 * container that has it. Kept in memory only, and cleared when the world changes.
 */
public final class ChestFinderModule extends Module {
    private final Map<BlockPos, Set<Item>> seen = new HashMap<>();
    private Level level;
    private BlockPos looking;
    private int wait;

    public ChestFinderModule() {
        super("chest-finder", "Ochilgan sandiqlarni eslab, qo'ldagi buyum bor sandiqni belgilaydi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (level != mc.level) {
            seen.clear();
            looking = null;
            level = mc.level;
        }
        if (p.containerMenu instanceof ChestMenu menu) {
            if (looking == null) return;
            Set<Item> items = new HashSet<>();
            for (int i = 0; i < menu.getRowCount() * 9; i++) {
                ItemStack s = menu.getSlot(i).getItem();
                if (!s.isEmpty()) items.add(s.getItem());
            }
            seen.put(looking, items);
            return;
        }
        if (mc.screen != null) return;
        looking = null;
        if (mc.hitResult instanceof BlockHitResult hit) {
            var block = mc.level.getBlockState(hit.getBlockPos()).getBlock();
            if (block instanceof ChestBlock || block instanceof BarrelBlock) looking = hit.getBlockPos().immutable();
        }
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty() || wait-- > 0) return;
        wait = 10;
        BlockPos feet = p.blockPosition();
        BlockPos best = null;
        for (Map.Entry<BlockPos, Set<Item>> e : seen.entrySet()) {
            BlockPos pos = e.getKey();
            if (e.getValue().contains(held.getItem()) && (best == null || pos.distSqr(feet) < best.distSqr(feet))) best = pos;
        }
        if (best == null) return;
        for (int i = 1; i <= 8; i++) {
            mc.level.addParticle(ParticleTypes.END_ROD, best.getX() + 0.5, best.getY() + 1 + i * 0.25, best.getZ() + 0.5, 0, 0, 0);
        }
        p.displayClientMessage(Component.literal("Sandiq: " + best.getX() + " " + best.getY() + " " + best.getZ()), true);
    }

    @Override
    protected void onDisable() {
        seen.clear();
        looking = null;
    }
}
