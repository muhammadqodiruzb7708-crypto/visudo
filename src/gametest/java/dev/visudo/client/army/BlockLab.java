package dev.visudo.client.army;

import dev.visudo.army.Role;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Tajriba: o'yindagi har bir blok turi botning yo'lini to'sib turadi. Yo'lak uch blok kenglikda, blok ikkitasini egallaydi, bitta
 * tomoni ochiq (eshiklar esa butun yo'lni to'sadi). Bot blokni tanib, ustidan, ichidan yoki yonidan zarar ko'rmay o'tishi kerak.
 */
final class BlockLab {
    private static final int LANES = 12, LENGTH = 11, LIMIT = 260;

    private record Lane(Bot bot, BlockPos at) {
    }

    private final List<Block> todo = new ArrayList<>();
    private final List<Lane> lanes = new ArrayList<>();
    private final Map<String, String> failed = new TreeMap<>();
    private final Map<Integer, Block> now = new LinkedHashMap<>();
    private int start, done, slowest;
    private String slow = "";

    /** True - tugadi. */
    boolean tick(MinecraftServer s, ServerLevel lv, int t) {
        if (lanes.isEmpty()) {
            for (Block b : BuiltInRegistries.BLOCK) if (!(b instanceof LiquidBlock) && !b.defaultBlockState().isAir()) todo.add(b);
            for (int i = 0; i < LANES; i++) {
                BlockPos at = new BlockPos(i * 6, 200, 0);
                lanes.add(new Lane(Bot.join(s, lv, "Lane_" + i, Role.WORKER, at.getX() + 1.5, 201, 1.5, 0), at));
            }
            return false;
        }
        if (now.isEmpty()) {
            if (todo.isEmpty()) {
                System.out.println("BLOCKS checked " + done + ", failed " + failed.size() + ", slowest " + slow + " " + slowest + " ticks");
                failed.forEach((k, v) -> System.out.println("BLOCKS failed " + k + ": " + v));
                return true;
            }
            for (int i = 0; i < LANES && !todo.isEmpty(); i++) {
                Block b = todo.removeFirst();
                now.put(i, b);
                build(lv, lanes.get(i).at, b);
                Bot m = lanes.get(i).bot;
                m.warp(lv, lanes.get(i).at.getX() + 1.5, 201, 1.5);
                m.setHealth(20);
                m.clearFire();
                m.setTicksFrozen(0);
                m.removeAllEffects();
                m.nav.stop();
            }
            start = t;
            return false;
        }
        for (var it = now.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Lane l = lanes.get(e.getKey());
            Bot m = l.bot;
            if (t - start < 6) {
                it = null;
                break;
            }
            double gx = l.at.getX() + 1.5, gz = LENGTH - 1.5;
            if (t - start == 6 || m.nav.isDone() && (t + e.getKey()) % 10 == 0) m.nav.moveTo(gx, 201, gz, 1.0);
            boolean there = Math.hypot(m.getX() - gx, m.getZ() - gz) < 1.2;
            String name = BuiltInRegistries.BLOCK.getKey(e.getValue()).getPath(), why = null;
            if (m.isDeadOrDying()) why = "halok bo'ldi: " + (m.getLastDamageSource() == null ? "?" : m.getLastDamageSource().getMsgId());
            else if (there && m.getHealth() < 20) why = "zarar " + (20 - m.getHealth()) + " " + (m.getLastDamageSource() == null ? "?" : m.getLastDamageSource().getMsgId());
            else if (!there && t - start > LIMIT) why = "o'ta olmadi, z=" + String.format(java.util.Locale.ROOT, "%.1f x=%.1f y=%.1f", m.getZ(), m.getX() - l.at.getX(), m.getY());
            if (!there && why == null) continue;
            done++;
            if (why != null) failed.put(name, why);
            else if (t - start > slowest) {
                slowest = t - start;
                slow = name;
            }
            it.remove();
        }
        return false;
    }

    /** Devorli yo'lak: o'rtasida sinaladigan blok. */
    private static void build(ServerLevel lv, BlockPos at, Block b) {
        for (var e : lv.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new net.minecraft.world.phys.AABB(at).inflate(8, 6, 14), x -> !(x instanceof Bot))) if (!(e instanceof net.minecraft.world.entity.player.Player)) e.discard();
        for (int y = 5; y >= -1; y--) for (int x = -1; x <= 3; x++) for (int z = -1; z <= LENGTH; z++) lv.setBlock(at.offset(x, y, z), Blocks.AIR.defaultBlockState(), 18);
        for (int x = -1; x <= 3; x++) {
            for (int z = -1; z <= LENGTH; z++) {
                boolean wall = x == -1 || x == 3 || z == -1 || z == LENGTH;
                for (int y = -1; y <= (wall ? 4 : 0); y++) lv.setBlock(at.offset(x, y, z), Blocks.SMOOTH_STONE.defaultBlockState(), 18);
            }
        }
        BlockState s = b.defaultBlockState();
        boolean door = b instanceof DoorBlock;
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) s = s.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
        for (int x = 0; x <= 2; x++) {
            BlockPos p = at.offset(x, 1, LENGTH / 2);
            if (Gate.axis(s) >= 0 && x != 1) { // eshik va darvozaning ikki yoni devor: faqat o'zidan o'tiladi
                for (int y = 1; y <= 4; y++) lv.setBlock(at.offset(x, y, LENGTH / 2), Blocks.SMOOTH_STONE.defaultBlockState(), 18);
                continue;
            }
            if (Gate.axis(s) < 0 && x == 2) continue; // qolganlarining yonida bitta ochiq yo'l
            lv.setBlock(p, s, 18);
            if (door) {
                lv.setBlock(p.above(), s.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 18);
                for (int y = 3; y <= 4; y++) lv.setBlock(at.offset(x, y, LENGTH / 2), Blocks.SMOOTH_STONE.defaultBlockState(), 18);
                if (!((DoorBlock) b).type().canOpenByHand()) { // temir eshik: ikki tomonida tugma
                    BlockState button = Blocks.STONE_BUTTON.defaultBlockState();
                    lv.setBlock(at.offset(0, 2, LENGTH / 2 - 1), button.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH), 3);
                }
            }
        }
    }
}
