package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Outlines creatures with the game's own glow outline, so you see where they are through walls. The glow is a flag on
 * your own copy of the entity: nothing is sent to the server, and every flag this module set is cleared again when it
 * is switched off.
 */
public final class EspModule extends Module {
    private static final int GLOW_FLAG = 6;
    private final BoolSetting players = add(new BoolSetting("players", "O'yinchilarni ajratib ko'rsatadi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni ajratib ko'rsatadi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarni ajratib ko'rsatadi.", false));
    private final BoolSetting items = add(new BoolSetting("items", "Yerdagi buyumlarni ajratib ko'rsatadi.", false));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok).", 48, 8, 96));
    /** Ids of the entities this module made glow. */
    private final Set<Integer> mine = new HashSet<>();
    private ClientLevel lastLevel;

    public EspModule() {
        super("esp", "Maxluqlarni devor ortidan ham ko'rinadigan qilib (yorug' kontur bilan) ajratadi.", Category.RENDER);
    }

    private boolean wants(Entity e) {
        if (e instanceof Player) return players.get();
        if (e instanceof ItemEntity) return items.get();
        if (e instanceof Enemy) return hostile.get();
        if (e instanceof LivingEntity) return passive.get();
        return false;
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
        Set<Integer> now = new HashSet<>();
        for (Entity e : level.getEntities(p, new AABB(p.getX() - r, p.getY() - r, p.getZ() - r, p.getX() + r, p.getY() + r, p.getZ() + r))) {
            if (!wants(e) || e.distanceToSqr(p) > r * r) continue;
            now.add(e.getId());
            if (!e.isCurrentlyGlowing()) {
                e.setSharedFlag(GLOW_FLAG, true);
                mine.add(e.getId());
            }
        }
        // entities that left the range or the list of wanted kinds: clear the glow we gave them
        for (java.util.Iterator<Integer> it = mine.iterator(); it.hasNext(); ) {
            int id = it.next();
            if (now.contains(id)) continue;
            Entity e = level.getEntity(id);
            if (e != null) e.setSharedFlag(GLOW_FLAG, false);
            it.remove();
        }
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level == lastLevel) {
            for (int id : mine) {
                Entity e = mc.level.getEntity(id);
                if (e != null) e.setSharedFlag(GLOW_FLAG, false);
            }
        }
        mine.clear();
        lastLevel = null;
    }
}
