package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Cooldowns;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.TickRate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;

/**
 * Feeds grown animals next to you with their food from the hotbar (wheat for cows and sheep, seeds for chickens...),
 * so they breed. An animal that was fed is left alone for five minutes, as long as the game itself makes it wait.
 */
public final class AutoBreedModule extends Module {
    private static final int BREEDING_WAIT = 6000;

    private final IntSetting delay = add(new IntSetting("delay", "Ovqat berishlar orasidagi tik (20 tik = 1 soniya).", 5, 2, 40));
    private final IntSetting keep = add(new IntSetting("keep", "To'plamda shuncha ovqat doim qoladi.", 0, 0, 63));
    private final Cooldowns<Integer> fedLately = new Cooldowns<>();
    private final Place.Hand hand = new Place.Hand();
    private ClientLevel lastLevel;
    private int timer, fed;

    public AutoBreedModule() {
        super("auto-breed", "Yaqindagi katta hayvonlarni hotbar'dagi ovqati bilan boqib ko'paytiradi.", Category.WORLD);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public int fed() {
        return fed;
    }

    @Override
    protected void onEnable() {
        fedLately.clear();
        timer = fed = 0;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
        fedLately.clear();
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null) return;
        if (level != lastLevel) {
            fedLately.clear();
            lastLevel = level;
        }
        if (mc.screen != null || p.isUsingItem() || p.isShiftKeyDown() || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()) return;
        if (--timer > 0) return;
        hand.restore(p);
        double reach = Math.max(1.0, p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) - 0.4);
        long now = level.getGameTime();
        for (Animal a : level.getEntitiesOfClass(Animal.class, p.getBoundingBox().inflate(reach + 1.0))) {
            if (!a.isAlive() || a.isBaby() || fedLately.active(a.getId(), now)
                || a.getBoundingBox().distanceToSqr(p.getEyePosition()) > reach * reach || !p.hasLineOfSight(a)) continue;
            int slot = -1;
            for (int i = 0; i < 9 && slot < 0; i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (!s.isEmpty() && s.getCount() > keep.get() && a.isFood(s)) slot = i;
            }
            if (slot < 0) continue;
            hand.select(p, slot);
            if (mc.gameMode.interact(p, a, InteractionHand.MAIN_HAND) instanceof InteractionResult.Success) {
                p.swing(InteractionHand.MAIN_HAND);
                fed++;
            }
            fedLately.start(a.getId(), now, BREEDING_WAIT);
            timer = TickRate.shared().scale(delay.get());
            return;
        }
    }
}
