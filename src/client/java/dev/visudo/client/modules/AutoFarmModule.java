package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.TickRate;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Harvests ripe crops within reach (wheat, carrots, potatoes, beetroots, nether wart) and plants the same crop again
 * from the hotbar. One ordinary dig or right click at a time.
 */
public final class AutoFarmModule extends Module {
    private static final int FORGET_AFTER = 200;

    private record Sowing(Item seed, long since) {
    }

    private final BoolSetting replant = add(new BoolSetting("replant", "Hosil o'rniga hotbar'dagi urug'ni qayta ekadi.", true));
    private final IntSetting delay = add(new IntSetting("delay", "Harakatlar orasidagi tik (20 tik = 1 soniya).", 4, 1, 20));
    private final Map<BlockPos, Sowing> toSow = new LinkedHashMap<>();
    private final Place.Hand hand = new Place.Hand();
    private ClientLevel lastLevel;
    private int timer, harvested, sown;

    public AutoFarmModule() {
        super("auto-farm", "Pishgan ekinni o'rib, o'rniga qayta ekadi (qo'l yetadigan joyda).", Category.WORLD);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public int harvested() {
        return harvested;
    }

    public int sown() {
        return sown;
    }

    @Override
    protected void onEnable() {
        toSow.clear();
        timer = harvested = sown = 0;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
        toSow.clear();
    }

    /** The seed of a ripe crop, or null when the block is not a ripe crop this module knows. */
    private static Item ripeSeed(BlockState s) {
        if (s.is(Blocks.NETHER_WART)) return s.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE ? Items.NETHER_WART : null;
        Item seed = s.is(Blocks.WHEAT) ? Items.WHEAT_SEEDS : s.is(Blocks.CARROTS) ? Items.CARROT
            : s.is(Blocks.POTATOES) ? Items.POTATO : s.is(Blocks.BEETROOTS) ? Items.BEETROOT_SEEDS : null;
        if (seed == null) return null;
        return ((CropBlock) s.getBlock()).isMaxAge(s) ? seed : null;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null) return;
        if (level != lastLevel) {
            toSow.clear();
            lastLevel = level;
        }
        // never get in the way of what the player is doing by hand
        if (mc.screen != null || p.isUsingItem() || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()) return;
        if (--timer > 0) return;
        hand.restore(p); // the slot borrowed for the last sowing
        if (sow(mc, p, level) || harvest(mc, p, level)) timer = TickRate.shared().scale(delay.get());
    }

    private boolean sow(Minecraft mc, LocalPlayer p, ClientLevel level) {
        double reach = Breaking.reach(p);
        for (Iterator<Map.Entry<BlockPos, Sowing>> it = toSow.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Sowing> e = it.next();
            BlockPos pos = e.getKey();
            if (level.getGameTime() - e.getValue().since() > FORGET_AFTER) {
                it.remove();
                continue;
            }
            BlockState soil = level.getBlockState(pos.below());
            boolean wart = e.getValue().seed() == Items.NETHER_WART;
            if (!level.getBlockState(pos).isAir() || !soil.is(wart ? Blocks.SOUL_SAND : Blocks.FARMLAND)
                || Breaking.distSq(p, pos) > reach * reach) continue;
            int slot = -1;
            for (int i = 0; i < 9 && slot < 0; i++) if (p.getInventory().getItem(i).is(e.getValue().seed())) slot = i;
            if (slot < 0) continue;
            hand.select(p, slot);
            Vec3 at = Vec3.atCenterOf(pos.below()).add(0, 0.5, 0);
            BlockHitResult hit = new BlockHitResult(at, Direction.UP, pos.below(), false);
            if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success) {
                p.swing(InteractionHand.MAIN_HAND);
                sown++;
            }
            it.remove();
            return true;
        }
        return false;
    }

    private boolean harvest(Minecraft mc, LocalPlayer p, ClientLevel level) {
        double reach = Breaking.reach(p);
        int r = (int) Math.ceil(reach);
        BlockPos eye = BlockPos.containing(p.getEyePosition());
        BlockPos best = null;
        Item bestSeed = null;
        double bestDist = reach * reach;
        for (BlockPos pos : BlockPos.betweenClosed(eye.offset(-r, -r, -r), eye.offset(r, r, r))) {
            double d = Breaking.distSq(p, pos);
            if (d > bestDist) continue;
            Item seed = ripeSeed(level.getBlockState(pos));
            if (seed == null) continue;
            best = pos.immutable();
            bestSeed = seed;
            bestDist = d;
        }
        if (best == null) return false;
        if (mc.gameMode.startDestroyBlock(best, Direction.UP)) {
            p.swing(InteractionHand.MAIN_HAND);
            harvested++;
            if (replant.get()) toSow.put(best, new Sowing(bestSeed, level.getGameTime()));
        }
        return true;
    }
}
