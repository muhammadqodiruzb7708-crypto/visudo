package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.InventoryPlan;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Tidies the bag (the 27 slots above the hotbar): same items are merged, then everything is put in order by item name.
 * Switch it on (menu, key or /visudo toggle inventory-sort); it works while no screen is open, then switches itself off.
 */
public final class InventorySortModule extends Module {
    private final IntSetting speed = add(new IntSetting("speed", "Bir tikda nechta qadam (1 = sekin, 4 = tez).", 2, 1, 4));
    private int ticks;
    private boolean worked;

    public InventorySortModule() {
        super("inventory-sort", "Inventarni birlashtirib, tartib bilan terib chiqadi (keyin o'zi o'chadi).", Category.PLAYER);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    @Override
    protected void onEnable() {
        ticks = 0;
        worked = false;
    }

    private void finish(String message) {
        Chat.info(message);
        Modules.setEnabled(this, false);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) {
            Modules.setEnabled(this, false);
            return;
        }
        if (!Inv.ready(mc)) return;
        if (++ticks > 400) {
            finish("Tartiblash juda cho'zildi, to'xtatildi.");
            return;
        }
        int n = Inv.BAG_END - Inv.BAG_FIRST;
        String[] keys = new String[n];
        int[] counts = new int[n];
        int[] max = new int[n];
        Map<String, ItemStack> seen = new HashMap<>();
        for (int i = 0; i < n; i++) {
            ItemStack st = Inv.stack(p, Inv.BAG_FIRST + i);
            if (st.isEmpty()) continue;
            String key = Inv.path(st) + "|" + Integer.toHexString(st.getComponents().hashCode());
            ItemStack rep = seen.get(key);
            while (rep != null && !ItemStack.isSameItemSameComponents(rep, st)) { // two different items with one hash
                key += "+";
                rep = seen.get(key);
            }
            seen.putIfAbsent(key, st);
            keys[i] = key;
            counts[i] = st.getCount();
            max[i] = st.getMaxStackSize();
        }
        List<InventoryPlan.Op> ops = InventoryPlan.plan(keys, counts, max);
        if (ops.isEmpty()) {
            finish(worked ? "Inventar tartiblandi." : "Inventar allaqachon tartibda.");
            return;
        }
        worked = true;
        for (int i = 0; i < Math.min(speed.get(), ops.size()); i++) {
            InventoryPlan.Op op = ops.get(i);
            Inv.exchange(mc, Inv.BAG_FIRST + op.from(), Inv.BAG_FIRST + op.to());
        }
    }
}
