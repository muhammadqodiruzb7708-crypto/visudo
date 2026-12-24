package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.TickRate;
import dev.visudo.menu.HudCard;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Server sekinlashganda visudo taymerlarini (auto-farm, auto-breed, auto-fish) shunga mos uzaytiradi va
 * TPS, titrash va ping'ni kartada ko'rsatadi.
 */
public final class JitterCompensatorModule extends Module {
    private final BoolSetting card = add(new BoolSetting("card", "TPS va ping kartasini ko'rsatadi.", true));

    public JitterCompensatorModule() {
        super("tps-sync", "Server tezligini (TPS) o'lchab, visudo taymerlarini unga moslaydi.", Category.MISC);
    }

    public boolean showCard() {
        return card.get();
    }

    @Override
    protected void onEnable() {
        TickRate.shared().compensate(true);
    }

    @Override
    protected void onDisable() {
        TickRate.shared().compensate(false);
    }

    public List<HudCard.Row> rows() {
        TickRate r = TickRate.shared();
        Minecraft mc = Minecraft.getInstance();
        PlayerInfo info = mc.getConnection() == null || mc.player == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        boolean known = r.samples() > 0;
        String tps = known ? String.format(Locale.ROOT, "%.1f", r.tps()) : "o'lchanmoqda";
        int color = !known || r.tps() > 18 ? 0 : r.tps() > 12 ? 0xFFFFD84A : 0xFFFF6B6B;
        return List.of(new HudCard.Row("TPS", tps, color),
            new HudCard.Row("Titrash", known ? Math.round(r.jitterMillis()) + " ms" : "-", 0),
            new HudCard.Row("Ping", info == null ? "-" : info.getLatency() + " ms", 0),
            new HudCard.Row("10 tik →", r.scale(10) + " tik", 0));
    }
}
