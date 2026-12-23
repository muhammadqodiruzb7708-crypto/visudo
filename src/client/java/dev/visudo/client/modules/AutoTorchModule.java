package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Places a hotbar torch at the player's feet when the block light there is low. */
public final class AutoTorchModule extends Module {
    private final IntSetting light = add(new IntSetting("light", "Blok yorug'ligi shundan past bo'lsa mash'ala qo'yadi.", 4, 1, 12));
    private int wait;

    public AutoTorchModule() {
        super("auto-torch", "Qorong'i joyga mash'ala qo'yadi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null || mc.gameMode == null || mc.screen != null || p.isUsingItem() || !p.onGround()) return;
        BlockPos pos = p.blockPosition();
        BlockPos floor = pos.below();
        if (!mc.level.getBlockState(pos).isAir() || !mc.level.getBlockState(floor).isFaceSturdy(mc.level, floor, Direction.UP)) return;
        if (mc.level.getBrightness(LightLayer.BLOCK, pos) >= light.get()) return;
        for (int i = 0; i < 9; i++) {
            if (p.getInventory().getItem(i).is(Items.TORCH)) {
                int old = p.getInventory().getSelectedSlot();
                p.getInventory().setSelectedSlot(i);
                Vec3 hit = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, Direction.UP, floor, false));
                p.getInventory().setSelectedSlot(old);
                wait = 20;
                return;
            }
        }
    }
}
