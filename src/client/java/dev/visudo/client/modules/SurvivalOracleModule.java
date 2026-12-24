package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.survival.SurvivalOracle;
import dev.visudo.menu.HudCard;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;

/**
 * Ochlik, jon, tun va yaqin raqiblarni hisobga olib, keyingi harakatni tavsiya qiladi (ovqatlanish, boshpana,
 * jang, oziq-ovqat izlash). Faqat maslahat: hech narsani o'zi bajarmaydi.
 */
public final class SurvivalOracleModule extends Module {
    private static final int EVERY = 20;

    private final IntSetting rollouts = add(new IntSetting("rollouts", "Har harakat uchun tasodifiy davomlar soni (ko'p = aniqroq, sekinroq).", 300, 50, 2000));
    private final BoolSetting card = add(new BoolSetting("card", "Kartani ko'rsatadi.", true));
    private SurvivalOracle.Result result;
    private int timer;

    public SurvivalOracleModule() {
        super("survival-oracle", "Ochlik, jon, tun va raqiblarga qarab keyingi harakatni tavsiya qiladi. Faqat maslahat.", Category.PLAYER);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public SurvivalOracle.Result result() {
        return result;
    }

    public boolean showCard() {
        return card.get();
    }

    @Override
    protected void onEnable() {
        result = null;
        timer = 0;
    }

    @Override
    protected void onDisable() {
        result = null;
    }

    private static boolean hasFood(LocalPlayer p) {
        for (int i = 0; i < 36; i++) {
            if (p.getInventory().getItem(i).get(DataComponents.FOOD) != null) return true;
        }
        return p.getOffhandItem().get(DataComponents.FOOD) != null;
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = EVERY;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        result = null;
        if (p == null || level == null || !p.isAlive() || p.isSpectator()) return;
        int threats = Foes.near(p, level, 16, false, true).size();
        boolean night = level.getDayTime() % 24000 >= 13000;
        boolean sheltered = !level.canSeeSky(p.blockPosition());
        SurvivalOracle.State s = new SurvivalOracle.State((int) Math.ceil(p.getHealth()), p.getFoodData().getFoodLevel(),
            night, Math.min(threats, 4), hasFood(p), sheltered);
        result = SurvivalOracle.plan(s, rollouts.get(), level.getGameTime(), 8);
    }

    private static String title(SurvivalOracle.Action a) {
        return switch (a) {
            case EAT -> "Ovqatlanish";
            case SHELTER -> "Boshpana qurish";
            case FIGHT -> "Jang";
            case GATHER -> "Oziq-ovqat izlash";
            case WAIT -> "Kutish";
        };
    }

    public List<HudCard.Row> rows() {
        if (result == null) return List.of(new HudCard.Row("Holat", "kutilmoqda", 0));
        int color = switch (result.best()) {
            case EAT, GATHER -> 0xFFFFD84A;
            case SHELTER, FIGHT -> 0xFFFF6B6B;
            case WAIT -> 0xFF8CF0A0;
        };
        return List.of(new HudCard.Row("Tavsiya", title(result.best()), color),
            new HudCard.Row("Natija", String.format(java.util.Locale.ROOT, "%.1f", result.value()), 0));
    }
}
