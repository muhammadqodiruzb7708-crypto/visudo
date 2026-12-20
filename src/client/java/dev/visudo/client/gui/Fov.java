package dev.visudo.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * The vertical field of view the game is drawing with right now. The option in the video settings is only the base:
 * sprinting, speed and flying widen it a little ("FOV effects"). A marker on the screen must use the widened value or it
 * drifts away from the creature while you run, so this follows the same rule and the same easing as the game.
 */
final class Fov {
    private static double eased = 1.0;
    private static long last;

    private Fov() {
    }

    static double vertical(Minecraft mc, LocalPlayer p) {
        double target = 1.0;
        var abilities = p.getAbilities();
        double walk = abilities.getWalkingSpeed();
        if (walk > 0 && !Double.isNaN(walk) && !Double.isInfinite(walk)) {
            double f = 1.0;
            if (abilities.flying) f *= 1.1;
            f *= (p.getAttributeValue(Attributes.MOVEMENT_SPEED) / walk + 1.0) / 2.0;
            double scale = mc.options.fovEffectScale().get();
            target = 1.0 + (f - 1.0) * scale;
        }
        long now = System.nanoTime();
        double dt = last == 0 ? 0.05 : Math.min(0.25, (now - last) / 1e9);
        last = now;
        eased += (target - eased) * (1.0 - Math.pow(0.5, dt * 20.0)); // the game moves half way every tick
        return mc.options.fov().get() * eased;
    }
}
