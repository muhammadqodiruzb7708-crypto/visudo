package dev.visudo.client.modules;

import dev.visudo.core.Armor;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Puts on the best armor from your inventory and swaps a worn piece for a clearly better one. Looks at the material and
 * the wear left, not at enchantments. An elytra or a pumpkin on your head is left alone.
 */
public final class AutoArmorModule extends Module {
    private final IntSetting delay = add(new IntSetting("delay", "Tekshiruvlar orasidagi tik (20 tik = 1 soniya).", 5, 1, 40));
    private final int[] fails = new int[4];
    private final int[] pause = new int[4];
    private int timer;

    public AutoArmorModule() {
        super("auto-armor", "Inventardagi eng yaxshi zirhni o'zi kiyadi.", Category.PLAYER);
    }

    @Override
    protected void onEnable() {
        timer = 0;
        java.util.Arrays.fill(fails, 0);
        java.util.Arrays.fill(pause, 0);
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = delay.get();
        Minecraft mc = Minecraft.getInstance();
        if (!Inv.ready(mc)) return;
        LocalPlayer p = mc.player;
        for (int s = 0; s < 4; s++) {
            if (pause[s] > 0) {
                pause[s]--;
                continue;
            }
            if (equip(mc, p, s)) return; // one piece per check
        }
    }

    private boolean equip(Minecraft mc, LocalPlayer p, int s) {
        int armorSlot = Inv.ARMOR_FIRST + s;
        ItemStack worn = Inv.stack(p, armorSlot);
        int wornScore = -100;
        if (!worn.isEmpty()) {
            if (Armor.slot(Inv.path(worn)) != s) return false;
            wornScore = Armor.score(Inv.path(worn), Inv.durability(worn));
        }
        int best = -1, bestScore = Integer.MIN_VALUE;
        for (int i = Inv.BAG_FIRST; i < Inv.HOTBAR_END; i++) {
            ItemStack st = Inv.stack(p, i);
            if (st.isEmpty() || Armor.slot(Inv.path(st)) != s) continue;
            double left = Inv.durability(st);
            if (!Armor.usable(left)) continue;
            int sc = Armor.score(Inv.path(st), left);
            if (sc > bestScore) {
                bestScore = sc;
                best = i;
            }
        }
        if (best < 0 || !Armor.better(bestScore, wornScore)) return false;
        ItemStack before = worn.copy();
        Inv.exchange(mc, best, armorSlot);
        if (!ItemStack.matches(Inv.stack(p, armorSlot), before)) {
            fails[s] = 0;
        } else if (++fails[s] >= 3) { // cursed or locked: stop trying for a while
            fails[s] = 0;
            pause[s] = 40;
        }
        return true;
    }
}
