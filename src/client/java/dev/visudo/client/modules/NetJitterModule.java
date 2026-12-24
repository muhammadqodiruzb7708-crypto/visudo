package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.net.Jitter;
import dev.visudo.menu.HudCard;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;

/**
 * Ping va jitter'ni o'lchab ko'rsatadi. O'yin vaqtini o'zgartirmaydi: tarmoq sekin bo'lganda bu faqat xabar beradi.
 */
public final class NetJitterModule extends Module {
    private static final int EVERY = 10;

    private final BoolSetting card = add(new BoolSetting("card", "Kartani ko'rsatadi.", true));
    private final Jitter jitter = new Jitter();
    private int timer;

    public NetJitterModule() {
        super("net-jitter", "Ping va jitter'ni o'lchaydi, sekin tarmoqda ogohlantiradi. O'yin vaqtiga aralashmaydi.", Category.MISC);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public Jitter jitter() {
        return jitter;
    }

    public boolean showCard() {
        return card.get();
    }

    @Override
    protected void onEnable() {
        jitter.reset();
        timer = 0;
    }

    @Override
    protected void onDisable() {
        jitter.reset();
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = EVERY;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) return;
        PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        if (info != null) jitter.add(info.getLatency());
    }

    public List<HudCard.Row> rows() {
        if (jitter.samples() == 0) return List.of(new HudCard.Row("Ping", "o'lchanmoqda", 0));
        int color = jitter.slow() ? 0xFFFF6B6B : 0xFF8CF0A0;
        return List.of(new HudCard.Row("Ping", Math.round(jitter.mean()) + " ms", color),
            new HudCard.Row("Jitter", Math.round(jitter.jitter()) + " ms", jitter.jitter() > 30 ? 0xFFFFD84A : 0),
            new HudCard.Row("Tavsiya bufer", Math.round(jitter.bufferMillis()) + " ms", 0));
    }
}
