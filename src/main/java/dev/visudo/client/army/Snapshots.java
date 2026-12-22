package dev.visudo.client.army;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/** What the web page and the wand get to see: a copy of the army's state that other threads may read. */
final class Snapshots {
    private Snapshots() {
    }

    /** Unit and enemy positions for picking with the wand (client thread). */
    record Snap(String[] unitIds, double[][] unitPts, String[] enemyIds, String[] enemyTypes, double[][] enemyPts) {
        static final Snap EMPTY = new Snap(new String[0], new double[0][], new String[0], new String[0], new double[0][]);
    }

    static final int MAP_SIZE = 128;

    static double r1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    /** Living monsters near the owner. */
    static List<LivingEntity> enemies(ServerLevel lv, ServerPlayer owner) {
        AABB box = owner.getBoundingBox().inflate(64);
        List<LivingEntity> all = lv.getEntitiesOfClass(LivingEntity.class, box, e -> Units.isEnemy(e, dev.visudo.army.Role.ARCHER));
        return all.size() > 64 ? new ArrayList<>(all.subList(0, 64)) : all;
    }

    static String typeKey(LivingEntity e) {
        return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
    }
}
