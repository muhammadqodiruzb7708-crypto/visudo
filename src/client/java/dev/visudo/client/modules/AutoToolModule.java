package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** While you dig a block, picks the fastest tool from the hotbar; puts the old slot back when you stop. */
public final class AutoToolModule extends Module {
    private int previousSlot = -1;

    public AutoToolModule() {
        super("auto-tool", "Blokni qazishda eng tez asbobni o'zi tanlaydi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.screen != null) return;
        boolean digging = mc.options.keyAttack.isDown() && mc.hitResult instanceof BlockHitResult hit
            && hit.getType() == HitResult.Type.BLOCK;
        if (!digging) {
            restore(p);
            return;
        }
        BlockState state = mc.level.getBlockState(((BlockHitResult) mc.hitResult).getBlockPos());
        int current = p.getInventory().getSelectedSlot();
        int best = current;
        float bestSpeed = p.getInventory().getItem(current).getDestroySpeed(state);
        for (int i = 0; i < 9; i++) {
            ItemStack stack = p.getInventory().getItem(i);
            float speed = stack.getDestroySpeed(state);
            if (speed > bestSpeed + 0.01f) {
                bestSpeed = speed;
                best = i;
            }
        }
        if (best != current) {
            if (previousSlot < 0) previousSlot = current;
            p.getInventory().setSelectedSlot(best);
        }
    }

    private void restore(LocalPlayer p) {
        if (previousSlot >= 0) p.getInventory().setSelectedSlot(previousSlot);
        previousSlot = -1;
    }

    @Override
    protected void onDisable() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p != null) restore(p);
        previousSlot = -1;
    }
}
