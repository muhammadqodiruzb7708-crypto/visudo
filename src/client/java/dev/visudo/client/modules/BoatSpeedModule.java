package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/** Shows the speed of the boat being ridden and the best speed since the module was switched on. */
public final class BoatSpeedModule extends Module {
    private double lastX, lastZ, sum, best;
    private int ticks;
    private boolean riding;

    public BoatSpeedModule() {
        super("boat-speed", "Qayiq tezligi va eng yaxshi natijani ko'rsatadi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        Entity v = p == null ? null : p.getVehicle();
        String type = v == null ? "" : v.getType().getDescriptionId();
        if (!type.endsWith("boat") && !type.endsWith("raft")) {
            riding = false;
            return;
        }
        if (riding) {
            sum += Math.hypot(v.getX() - lastX, v.getZ() - lastZ);
            if (++ticks >= 10) {
                double speed = sum / ticks * 20;
                if (speed < 100) best = Math.max(best, speed);
                p.displayClientMessage(Component.literal("Tezlik " + round(speed) + " blok/s, eng yaxshi " + round(best)), true);
                sum = 0;
                ticks = 0;
            }
        } else {
            sum = 0;
            ticks = 0;
        }
        riding = true;
        lastX = v.getX();
        lastZ = v.getZ();
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }

    @Override
    protected void onDisable() {
        best = 0;
        riding = false;
    }
}
