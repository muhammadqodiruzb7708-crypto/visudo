package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;

/** Turns a little and swings the arm now and then, for AFK farms in your own world. */
public final class AntiAfkModule extends Module {
    private final IntSetting seconds = add(new IntSetting("seconds", "Necha soniyada bir harakat qiladi.", 30, 5, 300));
    private int ticks;

    public AntiAfkModule() {
        super("anti-afk", "Vaqti-vaqti bilan burilib, qo'lini silkitadi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || ++ticks < seconds.get() * 20) return;
        ticks = 0;
        p.setYRot(p.getYRot() + 15);
        p.swing(InteractionHand.MAIN_HAND);
    }

    @Override
    protected void onDisable() {
        ticks = 0;
    }
}
