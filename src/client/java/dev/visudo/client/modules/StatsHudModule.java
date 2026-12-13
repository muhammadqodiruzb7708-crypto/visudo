package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** A small card with the frame rate, your speed, the real clock and how much is left of the tool in your hand. */
public final class StatsHudModule extends Module {
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.BOTTOM_LEFT, Corners.ALL));
    private final BoolSetting fps = add(new BoolSetting("fps", "Kadr tezligini (FPS) ko'rsatadi.", true));
    private final BoolSetting speed = add(new BoolSetting("speed", "Tezligingizni (blok/soniya) ko'rsatadi.", true));
    private final BoolSetting clock = add(new BoolSetting("clock", "Haqiqiy soatni ko'rsatadi.", false));
    private final BoolSetting tool = add(new BoolSetting("tool", "Qo'ldagi asbob qancha chidashini ko'rsatadi.", true));

    private double lastX, lastZ;
    private boolean haveLast;
    private double blocksPerSecond;

    public StatsHudModule() {
        super("stats", "Ekranda FPS, tezlik, soat va asbob holatini ko'rsatadi.", Category.RENDER);
    }

    public String corner() {
        return corner.get();
    }

    @Override
    protected void onEnable() {
        haveLast = false;
        blocksPerSecond = 0;
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) return;
        if (haveLast) {
            double dx = p.getX() - lastX, dz = p.getZ() - lastZ;
            double now = Math.sqrt(dx * dx + dz * dz) * 20.0;
            blocksPerSecond = blocksPerSecond * 0.7 + now * 0.3;
        }
        lastX = p.getX();
        lastZ = p.getZ();
        haveLast = true;
    }

    /** The rows of the card. {@code framesPerSecond} is measured by the HUD. */
    public List<HudCard.Row> rows(int framesPerSecond) {
        List<HudCard.Row> rows = new ArrayList<>();
        if (fps.get()) {
            int color = framesPerSecond >= 50 ? 0xFF7BD88F : framesPerSecond >= 25 ? 0xFFFFD84A : 0xFFFF7B7B;
            rows.add(new HudCard.Row("FPS", Integer.toString(framesPerSecond), color));
        }
        if (speed.get()) rows.add(new HudCard.Row("Tezlik", String.format("%.1f blok/s", blocksPerSecond), 0));
        if (clock.get()) {
            LocalTime t = LocalTime.now();
            rows.add(new HudCard.Row("Soat", String.format("%02d:%02d", t.getHour(), t.getMinute()), 0));
        }
        if (tool.get()) {
            LocalPlayer p = Minecraft.getInstance().player;
            ItemStack s = p == null ? ItemStack.EMPTY : p.getMainHandItem();
            if (!s.isEmpty() && s.isDamageableItem()) {
                int left = s.getMaxDamage() - s.getDamageValue();
                int pct = Math.round(100f * left / s.getMaxDamage());
                rows.add(new HudCard.Row("Asbob", left + " (" + pct + "%)", pct <= 10 ? 0xFFFF7B7B : pct <= 30 ? 0xFFFFD84A : 0));
            }
        }
        return rows;
    }
}
