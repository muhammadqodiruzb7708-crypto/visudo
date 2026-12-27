package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

/** While you hold a shulker box (either hand), a card lists what is inside, without placing it. */
public final class ShulkerViewModule extends Module implements CardModule {
    private static final int MAX_ROWS = 12;
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_LEFT, Corners.ALL));

    public ShulkerViewModule() {
        super("shulker-view", "Qo'ldagi shulker qutisi ichini ko'rsatadi.", Category.RENDER);
    }

    @Override
    public String corner() {
        return corner.get();
    }

    @Override
    public String title() {
        return "Shulker";
    }

    @Override
    public List<HudCard.Row> rows() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return List.of();
        ItemStack held = p.getMainHandItem();
        if (!Inv.path(held).endsWith("shulker_box")) held = p.getOffhandItem();
        if (!Inv.path(held).endsWith("shulker_box")) return List.of();
        ItemContainerContents contents = held.get(DataComponents.CONTAINER);
        List<HudCard.Row> rows = new ArrayList<>();
        if (contents != null) {
            for (ItemStack s : contents.nonEmptyItems()) {
                if (rows.size() == MAX_ROWS) {
                    rows.add(new HudCard.Row("...", "yana bor", 0));
                    break;
                }
                rows.add(new HudCard.Row(s.getHoverName().getString(), "x" + s.getCount(), 0));
            }
        }
        if (rows.isEmpty()) rows.add(new HudCard.Row("Ichi", "bo'sh", 0));
        return rows;
    }
}
