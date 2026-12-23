package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/** While attack is held on a creature, selects the best hotbar sword, or an axe against a raised shield. */
public final class AutoWeaponModule extends Module {
    public AutoWeaponModule() {
        super("auto-weapon", "Urishda eng yaxshi qurolni tanlaydi (qalqonga qarshi bolta).", Category.COMBAT);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.screen != null || p.isUsingItem() || !mc.options.keyAttack.isDown()) return;
        if (!(mc.hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity target)) return;
        boolean shield = target.isBlocking();
        int best = -1, bestScore = 0;
        for (int i = 0; i < 9; i++) {
            int score = score(p.getInventory().getItem(i), shield);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best >= 0) p.getInventory().setSelectedSlot(best);
    }

    private static int score(ItemStack s, boolean shield) {
        boolean sword = s.is(ItemTags.SWORDS), axe = s.is(ItemTags.AXES);
        if (!sword && !axe) return 0;
        String id = Inv.path(s);
        int material = id.startsWith("netherite") ? 6 : id.startsWith("diamond") ? 5 : id.startsWith("iron") ? 4
            : id.startsWith("copper") ? 3 : id.startsWith("stone") ? 2 : 1;
        return material + ((shield ? axe : sword) ? 10 : 0);
    }
}
