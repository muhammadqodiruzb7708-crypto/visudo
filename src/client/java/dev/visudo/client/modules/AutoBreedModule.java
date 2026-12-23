package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;

/** Feeds nearby adult animals with the food in the main hand, each at most once in five minutes. */
public final class AutoBreedModule extends Module {
    private final Map<Integer, Long> fed = new HashMap<>();
    private int wait;

    public AutoBreedModule() {
        super("auto-breed", "Qo'ldagi ovqat bilan yaqindagi hayvonlarni ko'paytiradi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (wait-- > 0 || p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        ItemStack food = p.getMainHandItem();
        if (food.isEmpty()) return;
        long now = mc.level.getGameTime();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Animal a && !a.isBaby() && a.isFood(food) && p.distanceTo(a) <= 3 && p.hasLineOfSight(a)
                    && now - fed.getOrDefault(a.getId(), -6000L) >= 6000) {
                mc.gameMode.interact(p, a, InteractionHand.MAIN_HAND);
                fed.put(a.getId(), now);
                wait = 10;
                return;
            }
        }
    }

    @Override
    protected void onDisable() {
        fed.clear();
    }
}
