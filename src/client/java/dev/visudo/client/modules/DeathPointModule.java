package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

/** Remembers where the player died and shows the way back until they get there. */
public final class DeathPointModule extends Module {
    private BlockPos point;
    private String dimension;
    private boolean dead;
    private int wait;

    public DeathPointModule() {
        super("death-point", "O'lgan joyingizni eslab, masofani ko'rsatadi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        String here = p.level().dimension().toString();
        if (p.isDeadOrDying()) {
            if (!dead) {
                point = p.blockPosition();
                dimension = here;
                p.displayClientMessage(Component.literal("O'lim joyi: " + point.getX() + " " + point.getY() + " " + point.getZ()), false);
            }
            dead = true;
            return;
        }
        dead = false;
        if (point == null || !here.equals(dimension) || wait-- > 0) return;
        wait = 20;
        double distance = Math.sqrt(point.distSqr(p.blockPosition()));
        if (distance < 3) {
            point = null;
            return;
        }
        p.displayClientMessage(Component.literal("O'lim joyigacha " + Math.round(distance) + " blok: " + point.getX() + " " + point.getY() + " " + point.getZ()), true);
    }

    @Override
    protected void onDisable() {
        point = null;
        dead = false;
    }
}
