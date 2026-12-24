package dev.visudo.client.modules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/** Jang modullari uchun raqiblar: boshqa o'yinchilar (ijodiy va kuzatuvchidan tashqari) va dushman maxluqlar. */
final class Foes {
    private Foes() {
    }

    /** {@code range} ichidagilar, eng yaqini birinchi. */
    static List<LivingEntity> near(LocalPlayer p, ClientLevel level, double range, boolean players, boolean hostile) {
        List<LivingEntity> out = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range), e -> {
            if (e == p || !e.isAlive() || e.distanceTo(p) > range) return false;
            if (e instanceof Player other) return players && !other.isCreative() && !other.isSpectator();
            return hostile && e instanceof Enemy;
        }));
        out.sort(Comparator.comparingDouble(p::distanceToSqr));
        return out;
    }
}
