package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.SpawnRisk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Marks the ground where hostile creatures can appear, so you know where a torch is missing: red = at any time,
 * yellow = in the dark of night. Made for the Overworld. A picture over the game, nothing is changed or sent.
 */
public final class LightOverlayModule extends Module {
    public record Spot(BlockPos pos, SpawnRisk risk) {
    }

    private final IntSetting radius = add(new IntSetting("radius", "Tekshiriladigan masofa (blok).", 12, 4, 24));
    private final IntSetting count = add(new IntSetting("count", "Eng ko'pi nechta belgi ko'rsatiladi.", 200, 20, 500));
    private final BoolSetting night = add(new BoolSetting("night", "Faqat tunda xavfli joylarni ham (sariq) ko'rsatadi.", true));
    private final BoolSetting walls = add(new BoolSetting("through-walls", "Devor ortidagi joylarni ham ko'rsatadi.", false));
    private List<Spot> spots = List.of();
    private int timer;

    public LightOverlayModule() {
        super("light-overlay", "Maxluq paydo bo'la oladigan qorong'i joylarni belgilaydi (mash'ala qayerga kerak).", Category.RENDER);
    }

    /** Nearest first. */
    public List<Spot> spots() {
        return spots;
    }

    @Override
    protected void onEnable() {
        timer = 0;
    }

    @Override
    protected void onDisable() {
        spots = List.of();
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = 10;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) {
            spots = List.of();
            return;
        }
        int r = radius.get();
        BlockPos c = p.blockPosition();
        List<Spot> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -6, -r), c.offset(r, 4, r))) {
            if (!free(level, pos)) continue;
            BlockPos below = pos.below();
            BlockState ground = level.getBlockState(below);
            if (!ground.isFaceSturdy(level, below, Direction.UP) || !ground.isValidSpawn(level, below, EntityType.ZOMBIE)
                || !free(level, pos.above())) continue;
            SpawnRisk risk = SpawnRisk.of(level.getBrightness(LightLayer.BLOCK, pos), level.getBrightness(LightLayer.SKY, pos));
            if (risk == SpawnRisk.SAFE || (risk == SpawnRisk.NIGHT && !night.get())) continue;
            found.add(new Spot(pos.immutable(), risk));
        }
        found.sort(Comparator.comparingDouble(s -> s.pos().distSqr(c)));
        Vec3 eye = p.getEyePosition();
        List<Spot> out = new ArrayList<>();
        for (Spot s : found) {
            if (out.size() >= count.get()) break;
            if (walls.get() || visible(level, p, eye, s.pos())) out.add(s);
        }
        spots = List.copyOf(out);
    }

    private static boolean free(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.getFluidState().isEmpty() && s.getCollisionShape(level, pos).isEmpty();
    }

    private static boolean visible(ClientLevel level, LocalPlayer p, Vec3 eye, BlockPos pos) {
        Vec3 to = new Vec3(pos.getX() + 0.5, pos.getY() + 0.05, pos.getZ() + 0.5);
        return level.clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
    }
}
