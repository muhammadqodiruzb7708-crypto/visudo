package dev.visudo.client.modules;

import dev.visudo.core.sim.BoxBuffer;
import dev.visudo.core.sim.SimWorld;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Simulyator uchun mijoz dunyosi. Bitta o'zgaruvchan pozitsiya obyekti qayta ishlatiladi. */
final class PlayerSimWorld implements SimWorld {
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private LocalPlayer player;
    private ClientLevel level;

    void bind(LocalPlayer p, ClientLevel lv) {
        player = p;
        level = lv;
    }

    @Override
    public void collisions(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, BoxBuffer out) {
        for (VoxelShape shape : level.getBlockCollisions(player, new AABB(minX, minY, minZ, maxX, maxY, maxZ))) {
            shape.forAllBoxes(out::add);
        }
    }

    private BlockState at(int x, int y, int z) {
        return level.getBlockState(pos.set(x, y, z));
    }

    @Override
    public double slipperiness(int x, int y, int z) {
        return at(x, y, z).getBlock().getFriction();
    }

    @Override
    public double speedFactor(int x, int y, int z) {
        return at(x, y, z).getBlock().getSpeedFactor();
    }

    @Override
    public double jumpFactor(int x, int y, int z) {
        return at(x, y, z).getBlock().getJumpFactor();
    }

    @Override
    public boolean unsupported(int x, int y, int z) {
        if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) return true;
        BlockState s = at(x, y, z);
        return !s.getFluidState().isEmpty() || s.is(BlockTags.CLIMBABLE) || s.is(BlockTags.BEDS) || s.is(Blocks.COBWEB)
            || s.is(Blocks.SLIME_BLOCK) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.SWEET_BERRY_BUSH);
    }
}
