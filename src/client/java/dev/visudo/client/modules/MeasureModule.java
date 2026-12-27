package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Right-click two blocks with a stick to get the distance and box size between them. */
public final class MeasureModule extends Module {
    private BlockPos first;
    private boolean held;

    public MeasureModule() {
        super("measure-tape", "Tayoq bilan ikki blokni bosib, oraliqni o'lchaydi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null) return;
        boolean down = mc.options.keyUse.isDown();
        boolean pressed = down && !held;
        held = down;
        if (!pressed || !p.getMainHandItem().is(Items.STICK)) return;
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos pos = hit.getBlockPos().immutable();
        if (first == null) {
            first = pos;
            p.displayClientMessage(Component.literal("Birinchi nuqta belgilandi"), true);
            return;
        }
        int x = Math.abs(pos.getX() - first.getX()) + 1, y = Math.abs(pos.getY() - first.getY()) + 1, z = Math.abs(pos.getZ() - first.getZ()) + 1;
        double distance = Math.round(Math.sqrt(pos.distSqr(first)) * 10) / 10.0;
        p.displayClientMessage(Component.literal("Masofa " + distance + ", o'lcham " + x + " x " + y + " x " + z + " = " + (long) x * y * z + " blok"), false);
        first = null;
    }

    @Override
    protected void onDisable() {
        first = null;
    }
}
