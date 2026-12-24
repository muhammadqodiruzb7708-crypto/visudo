package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.List;
import net.minecraft.client.Minecraft;

/** A card with the number of the day and the time left until night or morning. */
public final class DayCounterModule extends Module implements CardModule {
    private static final long DAY = 24000, NIGHT_FROM = 13000;
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_LEFT, Corners.ALL));

    public DayCounterModule() {
        super("day-counter", "Nechanchi kun va kechagacha qancha vaqt qolganini ko'rsatadi.", Category.RENDER);
    }

    @Override
    public String corner() {
        return corner.get();
    }

    @Override
    public String title() {
        return "Kun";
    }

    @Override
    public List<HudCard.Row> rows() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return List.of();
        long time = mc.level.getDayTime();
        long now = Math.floorMod(time, DAY);
        boolean night = now >= NIGHT_FROM;
        long seconds = ((night ? DAY : NIGHT_FROM) - now) / 20;
        String left = seconds / 60 + ":" + String.format("%02d", seconds % 60);
        return List.of(new HudCard.Row("Kun", Long.toString(time / DAY + 1), 0),
            new HudCard.Row(night ? "Tonggacha" : "Kechagacha", left, 0));
    }
}
