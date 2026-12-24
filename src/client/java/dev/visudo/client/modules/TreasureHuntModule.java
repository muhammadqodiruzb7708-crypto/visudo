package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

/** A hot-and-cold game: a hidden spot is picked nearby and the player is told whether they are getting closer. */
public final class TreasureHuntModule extends Module {
    private final IntSetting radius = add(new IntSetting("radius", "Xazina shu radius ichida yashirinadi.", 40, 10, 200));
    private final Random random = new Random();
    private boolean hidden;
    private int x, z, ticks, found;
    private double last;

    public TreasureHuntModule() {
        super("treasure-hunt", "Issiq-sovuq o'yini: yashirin xazinani toping.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (!hidden) {
            double a = random.nextDouble() * Math.PI * 2;
            double r = radius.get() * (0.5 + random.nextDouble() / 2);
            x = (int) Math.floor(p.getX() + Math.cos(a) * r);
            z = (int) Math.floor(p.getZ() + Math.sin(a) * r);
            last = r;
            ticks = 0;
            hidden = true;
            p.displayClientMessage(Component.literal("Xazina yashirildi. Toping!"), false);
            return;
        }
        if (++ticks % 10 != 0) return;
        double distance = Math.hypot(p.getX() - x - 0.5, p.getZ() - z - 0.5);
        if (distance < 2) {
            found++;
            for (int i = 0; i < 40; i++) {
                mc.level.addParticle(ParticleTypes.HAPPY_VILLAGER, p.getX() + random.nextDouble() * 2 - 1,
                    p.getY() + random.nextDouble() * 2, p.getZ() + random.nextDouble() * 2 - 1, 0, 0, 0);
            }
            p.displayClientMessage(Component.literal("Topdingiz! Vaqt: " + ticks / 20 + " s. Jami xazina: " + found), false);
            hidden = false;
            return;
        }
        String heat = distance < 8 ? "Juda issiq" : distance < 16 ? "Issiq" : distance < 32 ? "Iliq" : "Sovuq";
        String trend = distance < last - 0.5 ? " (yaqinlashyapsiz)" : distance > last + 0.5 ? " (uzoqlashyapsiz)" : "";
        last = distance;
        p.displayClientMessage(Component.literal(heat + trend), true);
    }

    @Override
    protected void onDisable() {
        hidden = false;
        found = 0;
    }
}
