package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Writes where you died into your own chat, so that you can go back for your things. Nothing is sent to others. */
public final class DeathCoordsModule extends Module {
    private boolean told;

    public DeathCoordsModule() {
        super("death-coords", "O'lgan joyingiz koordinatasini chatga yozadi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        if (p.getHealth() > 0) {
            told = false;
        } else if (!told) {
            told = true;
            BlockPos at = p.blockPosition();
            String where = at.getX() + " " + at.getY() + " " + at.getZ();
            p.displayClientMessage(Component.literal("O'lgan joyingiz: " + where), false);
        }
    }
}
