package dev.visudo.client.army;

import dev.visudo.army.Role;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RangedBowAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/** Making, configuring and recognising the game entities behind army units. */
final class Units {
    static final String TAG = "visudo_army";

    private Units() {
    }

    static boolean isArmy(Entity e) {
        return e.getTags().contains(TAG);
    }

    /** Soldiers are husks (they do not burn in the sun), archers skeletons, workers zombie villagers. */
    static Mob create(ServerLevel level, Role role, double x, double y, double z, String name) {
        EntityType<? extends Mob> type = switch (role) {
            case SOLDIER -> EntityType.HUSK;
            case ARCHER -> EntityType.SKELETON;
            case WORKER -> EntityType.ZOMBIE_VILLAGER;
        };
        Mob mob = type.create(level, EntitySpawnReason.COMMAND);
        if (mob == null) return null;
        mob.setPos(x, y, z);
        configure(mob, role, name);
        setAttr(mob, Attributes.MAX_HEALTH, role == Role.WORKER ? 20 : 30);
        mob.setHealth(mob.getMaxHealth());
        if (role == Role.SOLDIER) {
            setAttr(mob, Attributes.ATTACK_DAMAGE, 4.0);
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_SWORD));
        } else if (role == Role.ARCHER) {
            // The bow goal is put back by the skeleton itself when it gets a bow.
            mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        }
        mob.setDropChance(EquipmentSlot.MAINHAND, 0.0f);
        level.addFreshEntity(mob);
        return mob;
    }

    /** Safe to call again on the same entity: used when a saved unit is found again after a reload. */
    static void configure(Mob mob, Role role, String name) {
        mob.addTag(TAG);
        mob.setPersistenceRequired();
        mob.setCanPickUpLoot(false);
        mob.setCustomName(Component.literal(name));
        mob.setCustomNameVisible(true);
        mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, MobEffectInstance.INFINITE_DURATION, 0, false, false));
        stripGoals(mob);
    }

    private static void setAttr(Mob mob, Holder<Attribute> a, double v) {
        AttributeInstance i = mob.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    /** Keeps swimming and the weapon goals; everything else (wandering, hunting the player, village chores) goes. */
    static void stripGoals(Mob mob) {
        for (WrappedGoal w : new ArrayList<>(mob.goalSelector.getAvailableGoals())) {
            Goal g = w.getGoal();
            if (!(g instanceof FloatGoal || g instanceof MeleeAttackGoal || g instanceof RangedBowAttackGoal<?>)) mob.goalSelector.removeGoal(g);
        }
        for (WrappedGoal w : new ArrayList<>(mob.targetSelector.getAvailableGoals())) mob.targetSelector.removeGoal(w.getGoal());
    }

    static boolean isEnemy(Entity e, Role role) {
        if (!(e instanceof LivingEntity le) || !le.isAlive() || le.isSpectator() || e instanceof Player || isArmy(e)) return false;
        EntityType<?> t = e.getType();
        if (t.getCategory() != MobCategory.MONSTER) return false;
        if (t == EntityType.ENDERMAN || t == EntityType.ZOMBIFIED_PIGLIN) return false;
        return t != EntityType.CREEPER || role == Role.ARCHER;
    }

    static LivingEntity nearestEnemy(ServerLevel lv, Unit u, Mob m, double cx, double cy, double cz, double r) {
        AABB box = new AABB(cx - r, cy - r, cz - r, cx + r, cy + r, cz + r);
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (LivingEntity e : lv.getEntitiesOfClass(LivingEntity.class, box, x -> isEnemy(x, u.role))) {
            if (e.distanceToSqr(cx, cy, cz) > r * r) continue;
            double d = e.distanceToSqr(m);
            if (d < bd) {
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
