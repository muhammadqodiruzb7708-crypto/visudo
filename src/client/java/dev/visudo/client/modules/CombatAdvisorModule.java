package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.combat.CombatAdvice;
import dev.visudo.menu.HudCard;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

/**
 * Jang holatiga qarab qaysi rejim ma'qulligini ko'rsatadi (hujum, masofa, qalqonni buzish, tuzoq, chiqish).
 * Faqat maslahat beradi: o'yinchini harakatlantirmaydi, hujum qilmaydi, o'z-o'zidan hech narsa bosmaydi.
 */
public final class CombatAdvisorModule extends Module {
    private static final int EVERY = 5;

    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarni hisobga oladi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni hisobga oladi.", true));
    private final BoolSetting card = add(new BoolSetting("card", "Kartani ko'rsatadi.", true));

    private CombatAdvice.Advice advice;
    private String target = "";
    private int timer;

    public CombatAdvisorModule() {
        super("combat-advisor", "Jang holatiga qarab rejim tavsiya qiladi (hujum, masofa, tuzoq, chiqish). Faqat maslahat.", Category.COMBAT);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public CombatAdvice.Advice advice() {
        return advice;
    }

    public boolean showCard() {
        return card.get();
    }

    @Override
    protected void onEnable() {
        advice = null;
        target = "";
        timer = 0;
    }

    @Override
    protected void onDisable() {
        advice = null;
    }

    private static int count(LocalPlayer p, net.minecraft.world.item.Item item) {
        int n = p.getOffhandItem().is(item) ? p.getOffhandItem().getCount() : 0;
        for (int i = 0; i < 36; i++) {
            var s = p.getInventory().getItem(i);
            if (s.is(item)) n += s.getCount();
        }
        return n;
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = EVERY;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        advice = null;
        target = "";
        if (p == null || level == null || !p.isAlive() || p.isSpectator()) return;
        List<LivingEntity> foes = Foes.near(p, level, 16, players.get(), hostile.get());
        boolean hazard = p.isOnFire() || p.isInLava();
        if (foes.isEmpty() && !hazard) return;
        LivingEntity foe = foes.isEmpty() ? null : foes.get(0);
        target = foe == null ? "" : foe.getName().getString();
        double distance = foe == null ? 0 : Math.sqrt(p.distanceToSqr(foe));
        boolean shielding = foe instanceof Player other && other.isBlocking();
        CombatAdvice.Situation s = new CombatAdvice.Situation(
            p.getHealth(),
            count(p, Items.TOTEM_OF_UNDYING), count(p, Items.ENDER_PEARL), shielding,
            p.getAttackStrengthScale(0) >= 0.9f,
            foe == null ? 0 : foe.getHealth() + foe.getAbsorptionAmount(), distance, hazard);
        advice = CombatAdvice.advise(s);
    }

    public List<HudCard.Row> rows() {
        if (advice == null) return List.of(new HudCard.Row("Holat", "tinch", 0xFF8CF0A0));
        int color = switch (advice.mode()) {
            case DISENGAGE -> 0xFFFF6B6B;
            case SHIELD_BREAK, TRAP -> 0xFFFFD84A;
            default -> 0xFF8CF0A0;
        };
        return List.of(new HudCard.Row("Rejim", advice.mode().title, color),
            new HudCard.Row("Nishon", target.isEmpty() ? "yo'q" : target, 0),
            new HudCard.Row("Sabab", advice.reason(), 0));
    }
}
