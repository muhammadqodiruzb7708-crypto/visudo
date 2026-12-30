package dev.visudo.client.army;

import dev.visudo.army.Role;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

/** Tajriba: yiqilish zarari, suv bilan qo'nish, ko'rish, eshitish, turtilishni sezish va eshikni ortidan yopish. */
final class SenseLab {
    private final List<String> out = new ArrayList<>();
    private Bot a, b;
    private Unit u;
    private int t0 = -1, stage;
    private double x0, z0;
    /** Shu bosqichdagi eng past joni (keyin tiklanib qoladi). */
    private float low = 20;

    private void check(String what, boolean ok, String got) {
        out.add((ok ? "ok   " : "FAIL ") + what + " (" + got + ")");
    }

    private static void floor(ServerLevel lv, int y) {
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) for (int k = 0; k <= 26; k++) lv.setBlock(new BlockPos(x, y + k, z), (k == 0 ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState(), 18);
    }

    /** True - tugadi. */
    boolean tick(MinecraftServer s, ServerLevel lv, int t) {
        if (a == null) {
            floor(lv, 200);
            a = Bot.join(s, lv, "Sense_A", Role.WORKER, 0.5, 201, 0.5, 0, true);
            b = Bot.join(s, lv, "Sense_B", Role.WORKER, 8.5, 201, 8.5, 0, true);
            u = new Unit("9", a.getUUID(), Role.WORKER, "Sense_A");
            u.bot = a;
            t0 = t;
            return false;
        }
        int d = t - t0;
        low = Math.min(low, a.getHealth());
        if (d == 80) {
            a.warp(lv, 0.5, 211, 0.5);
            low = 20;
        }
        if (d == 130) {
            check("10 blokdan yiqilganda zarar 7", Math.abs(low - 13) < 0.1, "jon " + low);
            a.setHealth(20);
            low = 20;
            a.warp(lv, 0.5, 204, 0.5);
        }
        if (d == 160) {
            check("3 blokdan zarar yo'q", low == 20, "jon " + low);
            lv.setBlock(new BlockPos(0, 201, 0), Blocks.HAY_BLOCK.defaultBlockState(), 3);
            a.warp(lv, 0.5, 212, 0.5);
        }
        if (d == 210) {
            check("pichan zararni yumshatadi", low > 17 && low < 20, "jon " + low);
            lv.setBlock(new BlockPos(0, 201, 0), Blocks.AIR.defaultBlockState(), 3);
            a.setHealth(20);
            low = 20;
            a.getInventory().setItem(20, new ItemStack(Items.WATER_BUCKET));
            a.warp(lv, 0.5, 225, 0.5);
        }
        if (d == 290) {
            boolean wet = false;
            for (BlockPos p : BlockPos.betweenClosed(-3, 201, -3, 3, 202, 3)) wet |= lv.getFluidState(p).isSource();
            check("24 blokdan suv chelagi bilan zararsiz qo'ndi", low == 20, "jon " + low);
            check("suvni chelakka qaytarib oldi", !wet && a.getInventory().countItem(Items.WATER_BUCKET) == 1, "chelak " + a.getInventory().countItem(Items.WATER_BUCKET) + " suv " + wet);
            // ko'rish: olmos rudasi toshga ko'milgan, keyin bir yuzi ochiladi
            for (BlockPos p : BlockPos.betweenClosed(5, 201, -1, 9, 205, 3)) lv.setBlock(p, Blocks.STONE.defaultBlockState(), 18);
            lv.setBlock(new BlockPos(6, 202, 1), Blocks.DIAMOND_ORE.defaultBlockState(), 18);
            a.warp(lv, 0.5, 201, 1.5);
        }
        if (d > 290 && d < 420) u.sight.look(lv, a, 20, 64, t);
        if (d == 350) {
            check("ko'milgan rudani bilmaydi", ore(lv) == null, "" + ore(lv));
            lv.setBlock(new BlockPos(5, 202, 1), Blocks.AIR.defaultBlockState(), 18);
        }
        if (d == 352) {
            check("ochilgan rudani ko'radi", ore(lv) != null, "" + ore(lv));
            for (int y = 201; y <= 205; y++) for (int z = -6; z <= 6; z++) lv.setBlock(new BlockPos(3, y, z), Blocks.STONE.defaultBlockState(), 18);
        }
        if (d == 354) {
            check("devor ortidagi ruda ko'rinmaydi", ore(lv) == null, "" + ore(lv));
            // eshitish: devor ortidagi qadam tovushi
            check("jim turganini bilmaydi", !Sight.notices(a, b, 64), "masofa " + (int) a.distanceTo(b));
            lv.gameEvent(b, GameEvent.STEP, b.position());
            check("qadam tovushini eshitadi", Sight.notices(a, b, 64), "masofa " + (int) a.distanceTo(b));
            floor(lv, 200);
            a.warp(lv, 0.5, 201, 0.5);
            b.warp(lv, 0.5, 201, -4.5);
        }
        if (d == 380) {
            x0 = a.getX();
            z0 = a.getZ();
            b.nav.moveTo(0.5, 201, 5.5, 0.6);
        }
        if (d == 500) {
            check("turtilsa yo'l beradi", Math.hypot(a.getX() - x0, a.getZ() - z0) > 0.4 && b.getZ() > 4, String.format(java.util.Locale.ROOT, "surildi %.1f, narigisi z=%.1f", Math.hypot(a.getX() - x0, a.getZ() - z0), b.getZ()));
            // eshik: devor o'rtasida
            for (int y = 201; y <= 204; y++) for (int x = -12; x <= 12; x++) lv.setBlock(new BlockPos(x, y, 9), Blocks.STONE.defaultBlockState(), 18);
            BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH);
            lv.setBlock(new BlockPos(0, 201, 9), door, 18);
            lv.setBlock(new BlockPos(0, 202, 9), door.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 18);
            a.warp(lv, 0.5, 201, 5.5);
            b.warp(lv, -11.5, 201, -11.5);
            a.nav.moveTo(3.5, 201, 11.5, 1);
        }
        if (d == 620) {
            check("eshikni ochib o'tdi", a.getZ() > 10, "z=" + (int) a.getZ());
            check("ortidan yopdi", !lv.getBlockState(new BlockPos(0, 201, 9)).getValue(BlockStateProperties.OPEN), "");
            for (int x = -12; x <= 12; x++) lv.setBlock(new BlockPos(x, 200, 0), Blocks.AIR.defaultBlockState(), 18);
            a.warp(lv, 4.5, 201, 4.5);
        }
        if (d > 620 && d < 740) a.getMoveControl().setWantedPosition(4.5, 201, -6.5, 1); // to'g'ri jar tomonga
        if (d == 740) {
            check("jar chetidan yiqilmaydi", a.getY() > 200.5 && a.getHealth() == 20, "y=" + (int) a.getY());
            for (String l : out) System.out.println("SENSES " + l);
            return true;
        }
        return false;
    }

    private BlockPos ore(ServerLevel lv) {
        return u.sight.find(lv, a, 32, st -> st.is(Blocks.DIAMOND_ORE), p -> 0);
    }
}
