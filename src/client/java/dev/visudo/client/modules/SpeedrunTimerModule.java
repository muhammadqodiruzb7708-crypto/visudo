package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

/** A stopwatch for speedruns that notes when the Nether and the End are first reached. */
public final class SpeedrunTimerModule extends Module {
    private int ticks;
    private boolean nether, end;

    public SpeedrunTimerModule() {
        super("speedrun-timer", "Speedrun vaqti: Nether va End'ga yetgan paytni yozadi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        ticks++;
        if (!nether && p.level().dimension() == Level.NETHER) {
            nether = true;
            p.displayClientMessage(Component.literal("Nether: " + time()), false);
        }
        if (!end && p.level().dimension() == Level.END) {
            end = true;
            p.displayClientMessage(Component.literal("End: " + time()), false);
        }
        if (ticks % 20 == 0) p.displayClientMessage(Component.literal(time()), true);
    }

    private String time() {
        int s = ticks / 20;
        return String.format("%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    @Override
    protected void onDisable() {
        ticks = 0;
        nether = false;
        end = false;
    }
}
