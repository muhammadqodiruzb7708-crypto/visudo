package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * Puts a name tag with the creature's name and health above every mob. The tag is set on your own copy of the entity
 * only; nothing is sent to the server, and the tags this module made are removed when it is switched off. Mobs that
 * already have a name keep it.
 */
public final class NametagsModule extends Module {
    private final BoolSetting health = add(new BoolSetting("health", "Nom yonida joni (hp) ham yoziladi.", true));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok).", 32, 8, 64));
    /** Entity id to the text this module gave it. */
    private final Map<Integer, String> mine = new HashMap<>();
    private ClientLevel lastLevel;

    public NametagsModule() {
        super("nametags", "Maxluqlar tepasida nomi va jonini ko'rsatadi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) return;
        if (level != lastLevel) {
            mine.clear();
            lastLevel = level;
        }
        double r = range.get();
        java.util.Set<Integer> now = new java.util.HashSet<>();
        for (Entity e : level.getEntities(p, new AABB(p.getX() - r, p.getY() - r, p.getZ() - r, p.getX() + r, p.getY() + r, p.getZ() + r))) {
            if (!(e instanceof Mob mob) || !mob.isAlive() || mob.distanceToSqr(p) > r * r) continue;
            boolean ours = mine.containsKey(mob.getId());
            if (mob.hasCustomName() && !ours) continue;
            String text = mob.getType().getDescription().getString();
            if (health.get()) text += "  " + Math.round(mob.getHealth()) + "/" + Math.round(mob.getMaxHealth());
            now.add(mob.getId());
            if (!text.equals(mine.get(mob.getId()))) {
                mob.setCustomName(Component.literal(text));
                mine.put(mob.getId(), text);
            }
            mob.setCustomNameVisible(true);
        }
        for (Iterator<Integer> it = mine.keySet().iterator(); it.hasNext(); ) {
            int id = it.next();
            if (now.contains(id)) continue;
            clear(level.getEntity(id));
            it.remove();
        }
    }

    private static void clear(Entity e) {
        if (e == null) return;
        e.setCustomName(null);
        e.setCustomNameVisible(false);
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level == lastLevel) {
            for (int id : mine.keySet()) clear(mc.level.getEntity(id));
        }
        mine.clear();
        lastLevel = null;
    }
}
