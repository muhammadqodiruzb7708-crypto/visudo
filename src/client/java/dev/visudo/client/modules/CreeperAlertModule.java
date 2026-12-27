package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/** Warns when a creeper is close. */
public final class CreeperAlertModule extends Module {
    private final IntSetting range = add(new IntSetting("range", "Creeper shu masofadan yaqin bo'lsa ogohlantiradi.", 8, 3, 24));
    private int wait;

    public CreeperAlertModule() {
        super("creeper-alert", "Yaqinda creeper bo'lsa ogohlantiradi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null) return;
        wait = 10;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e.getType() == EntityType.CREEPER && p.distanceTo(e) <= range.get()) {
                p.displayClientMessage(Component.literal("Creeper! " + Math.round(p.distanceTo(e)) + " blok"), true);
                return;
            }
        }
    }
}
