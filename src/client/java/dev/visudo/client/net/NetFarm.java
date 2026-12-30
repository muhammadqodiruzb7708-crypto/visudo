package dev.visudo.client.net;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Bitta botning dehqonchiligi: pishgan ekinni yig'adi va urug'i bo'lsa o'sha joyga qayta ekadi. */
final class NetFarm {
    private static final int RADIUS = 10;
    private static final double REACH = 4.3;

    private BlockPos target;
    private Item seed;
    private int since, waitUntil;

    /** Bot borishi kerak bo'lgan joy: navbatdagi ekin, u bo'lmasa dala markazi. */
    Vec3 goal(NetBot bot, Vec3 center, Set<BlockPos> claimed) {
        if (target != null && (bot.ticks - since > 300 || !ripe(bot.world.getBlockState(target)) && !replant(bot))) target = null;
        if (target == null && bot.ticks >= waitUntil) {
            target = find(bot, BlockPos.containing(center), claimed);
            since = bot.ticks;
            if (target == null) waitUntil = bot.ticks + 40;
        }
        if (target == null) return center;
        claimed.add(target);
        return Vec3.atBottomCenterOf(target);
    }

    /** Miya yurgizib bo'lgach: yetsa ishni bajaradi, sal uzoq bo'lsa to'g'ri yaqinlashadi. */
    void act(NetBot bot) {
        if (target == null || bot.ticks < waitUntil) return;
        NetBody b = bot.body;
        Vec3 at = Vec3.atBottomCenterOf(target);
        if (b.eye().distanceTo(at) > REACH) {
            if (Math.hypot(at.x - b.x, at.z - b.z) < 6) {
                b.look(at.x, b.y + NetBody.EYE, at.z);
                b.forward = 1;
            }
            return;
        }
        b.forward = 0;
        b.look(at.x, at.y + 0.1, at.z);
        BlockState state = bot.world.getBlockState(target);
        if (ripe(state)) {
            seed = seedOf(state);
            bot.dig(Action.START_DESTROY_BLOCK, target, Direction.UP); // ekin bir zarbada uziladi
            waitUntil = bot.ticks + 8;
        } else if (replant(bot)) {
            int slot = slotOf(bot, seed);
            bot.hold(slot, 2);
            bot.useOn(target.below(), Direction.UP);
            seed = null;
            target = null;
            waitUntil = bot.ticks + 6;
        }
    }

    private boolean replant(NetBot bot) {
        return seed != null && bot.world.getBlockState(target).isAir() && bot.world.getBlockState(target.below()).is(Blocks.FARMLAND)
            && slotOf(bot, seed) >= 0;
    }

    private static int slotOf(NetBot bot, Item item) {
        for (int i = 9; i < 45; i++) if (bot.bag[i].is(item)) return i;
        return -1;
    }

    private static boolean ripe(BlockState s) {
        return s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s);
    }

    private static Item seedOf(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.WHEAT) return Items.WHEAT_SEEDS;
        if (b == Blocks.CARROTS) return Items.CARROT;
        if (b == Blocks.POTATOES) return Items.POTATO;
        return b == Blocks.BEETROOTS ? Items.BEETROOT_SEEDS : null;
    }

    private static BlockPos find(NetBot bot, BlockPos center, Set<BlockPos> claimed) {
        BlockPos best = null;
        double near = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-RADIUS, -2, -RADIUS), center.offset(RADIUS, 2, RADIUS))) {
            if (!ripe(bot.world.getBlockState(p)) || claimed.contains(p)) continue;
            double d = bot.body.pos().distanceToSqr(Vec3.atBottomCenterOf(p));
            if (d < near) {
                near = d;
                best = p.immutable();
            }
        }
        return best;
    }
}
