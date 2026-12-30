package dev.visudo.client.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * The creatures near the camera, as one shared list. The world is searched only every few ticks, and every module that
 * draws on the screen (esp, nametags, tracers) reads the same list, so switching on three of them costs no more than one.
 */
public final class View {
    public static final int OTHER = -1, PLAYER = 0, HOSTILE = 1, PASSIVE = 2, ITEM = 3, ALLY = 4;
    /** Name prefix of the army units (real players that belong to you). */
    public static final String ALLY_PREFIX = "UFQ_";

    private static final List<Entity> LIST = new ArrayList<>();
    private static ClientLevel level;
    private static long at = Long.MIN_VALUE;
    private static double radius;

    private View() {
    }

    public static int kind(Entity e) {
        if (e instanceof Player p) return p.getName().getString().startsWith(ALLY_PREFIX) ? ALLY : PLAYER;
        if (e instanceof ItemEntity) return ITEM;
        if (e instanceof ArmorStand) return OTHER;
        if (e instanceof Enemy) return HOSTILE;
        if (e instanceof LivingEntity) return PASSIVE;
        return OTHER;
    }

    /** Outline colour of a kind (opaque ARGB); the player picks them on the design page. */
    public static int color(int kind) {
        return dev.visudo.menu.Design.mark(kind);
    }

    /** Creatures (and items) within {@code r} blocks of the player, refreshed every four ticks. Do not change the list. */
    public static List<Entity> near(LocalPlayer p, ClientLevel lv, double r) {
        long now = lv.getGameTime();
        if (lv != level || r > radius || now - at >= 4 || now < at) {
            LIST.clear();
            for (Entity e : lv.getEntities(p, new AABB(p.getX() - r, p.getY() - r, p.getZ() - r, p.getX() + r, p.getY() + r, p.getZ() + r))) {
                if (kind(e) != OTHER) LIST.add(e);
            }
            level = lv;
            at = now;
            radius = r;
        }
        return LIST;
    }

    /** Forget the cached list (a new world, or the modules were all switched off). */
    public static void reset() {
        LIST.clear();
        level = null;
        at = Long.MIN_VALUE;
        radius = 0;
    }
}
