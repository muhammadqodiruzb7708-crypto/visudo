package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.FishingPlan;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.TickRate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Fishes with the rod in your hand: reels in when a fish bites and throws the line again. */
public final class AutoFishModule extends Module {
    private final BoolSetting recast = add(new BoolSetting("recast", "Baliqni tortib olgach qarmoqni yana tashlaydi.", true));
    private final IntSetting pause = add(new IntSetting("pause", "Qarmoq ishlatilgandan keyingi kutish (tik; 20 = 1 soniya).", 15, 5, 60));
    private final BoolSetting keepRod = add(new BoolSetting("keep-rod", "Sinishiga oz qolgan qarmoqni ishlatmaydi.", true));
    private final FishingPlan plan = new FishingPlan();
    private int reeled;

    public AutoFishModule() {
        super("auto-fish", "Baliq ilinganda o'zi tortadi va qarmoqni qayta tashlaydi.", Category.PLAYER);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    /** How many times the line was reeled in since the module was switched on. */
    public int reeled() {
        return reeled;
    }

    @Override
    protected void onEnable() {
        plan.reset();
        reeled = 0;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null) return;
        InteractionHand hand = p.getMainHandItem().is(Items.FISHING_ROD) ? InteractionHand.MAIN_HAND
            : p.getOffhandItem().is(Items.FISHING_ROD) ? InteractionHand.OFF_HAND : null;
        if (hand == null) {
            plan.reset();
            return;
        }
        ItemStack rod = p.getItemInHand(hand);
        if (keepRod.get() && rod.isDamageableItem() && rod.getMaxDamage() - rod.getDamageValue() <= 5) return;
        FishingHook hook = p.fishing;
        FishingPlan.Action action = plan.tick(hook != null, hook != null && hook.biting, hook != null && hook.onGround(),
            recast.get(), TickRate.shared().scale(pause.get()));
        if (action == FishingPlan.Action.WAIT) return;
        if (mc.gameMode.useItem(p, hand) instanceof InteractionResult.Success) {
            p.swing(hand);
            if (action == FishingPlan.Action.REEL) reeled++;
        }
    }
}
