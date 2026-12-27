package dev.visudo.client.army;

import dev.visudo.army.Role;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Recognising army bots and their enemies, and finding ground for them to stand on. */
final class Units {
    /** Tag the earlier (mob-based) version put on its units; such left-overs are removed when the army starts. */
    static final String LEGACY_TAG = "visudo_army";

    private Units() {
    }

    static boolean isArmy(Entity e) {
        return e instanceof Bot;
    }

    static boolean isEnemy(Entity e, Role role) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || le.isSpectator() || e instanceof Player) return false;
        EntityType<?> t = e.getType();
        if (t.getCategory() != MobCategory.MONSTER) return false;
        if (t == EntityType.ENDERMAN || t == EntityType.ZOMBIFIED_PIGLIN) return false;
        return t != EntityType.CREEPER || role == Role.ARCHER;
    }

    static LivingEntity nearestEnemy(ServerLevel lv, Unit u, Bot m, double cx, double cy, double cz, double r) {
        AABB box = new AABB(cx - r, cy - r, cz - r, cx + r, cy + r, cz + r);
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, box, x -> isEnemy(x, u.role))) {
            if (e.distanceToSqr(cx, cy, cz) > r * r) continue;
            double d = e.distanceToSqr(m);
            if (d < bd && Sight.notices(m, e, 64)) { // devor ortidagi jim mobni bilmaydi
                bd = d;
                best = e;
            }
        }
        return best;
    }

    /** The Y a unit should stand at in the column x,z: the given hint when it is a good spot, else the surface. */
    static double groundY(ServerLevel lv, double x, double z, double hint) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        BlockPos col = new BlockPos(ix, (int) Math.floor(hint), iz);
        if (!lv.hasChunkAt(col)) return hint;
        if (lv.getBlockState(col).getCollisionShape(lv, col).isEmpty() && !lv.getBlockState(col.below()).getCollisionShape(lv, col.below()).isEmpty()) {
            return col.getY();
        }
        return lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, ix, iz);
    }
}
