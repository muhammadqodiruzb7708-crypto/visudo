package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** A card with what is in your bag (without the hotbar), equal items added together. */
public final class InventoryHudModule extends Module implements CardModule {
    private static final int MAX_ROWS = 10;
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_LEFT, Corners.ALL));

    public InventoryHudModule() {
        super("inventory-hud", "Inventardagi buyumlarni ekranda ko'rsatadi.", Category.RENDER);
    }

    @Override
    public String corner() {
        return corner.get();
    }

    @Override
    public String title() {
        return "Inventar";
    }

    @Override
    public List<HudCard.Row> rows() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return List.of();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (int slot = Inv.BAG_FIRST; slot < Inv.BAG_END; slot++) {
            ItemStack s = Inv.stack(p, slot);
            if (!s.isEmpty()) counts.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
        }
        List<HudCard.Row> rows = new ArrayList<>();
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            if (rows.size() == MAX_ROWS) {
                rows.add(new HudCard.Row("...", "yana " + (counts.size() - MAX_ROWS) + " xil", 0));
                break;
            }
            rows.add(new HudCard.Row(e.getKey(), "x" + e.getValue(), 0));
        }
        return rows;
    }
}
