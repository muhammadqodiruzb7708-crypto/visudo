package dev.visudo.client.modules;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** O'yinchi qarab turgan blok, uzoqdan ham. */
final class Aim {
    static final double FAR = 120;

    private Aim() {
    }

    /** Qaralgan blok; hech narsa bo'lmasa IllegalStateException (menyu uni xabar qilib ko'rsatadi). */
    static BlockHitResult block() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) throw new IllegalStateException("Avval dunyoga kiring");
        HitResult h = p.pick(FAR, 1.0f, false);
        if (h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK) return b;
        throw new IllegalStateException("Biror blokka qarang (" + (int) FAR + " blokkacha)");
    }

    /** Qaralgan blok ustidagi yoki yonidagi bo'sh katak. */
    static BlockPos spot() {
        BlockHitResult b = block();
        return b.getBlockPos().relative(b.getDirection());
    }
}
