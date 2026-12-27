package dev.visudo.army;

import java.util.Locale;

/** What a single unit is doing right now. */
public enum OrderKind {
    IDLE("idle", "Kutmoqda"), MOVE("move", "Yurmoqda"), ATTACK_MOVE("attack_move", "Hujum bilan yurmoqda"),
    ATTACK("attack", "Hujum qilmoqda"), GUARD("guard", "Qo'riqlamoqda"), FOLLOW("follow", "Ergashmoqda"),
    PATROL("patrol", "Patrul"), MINE("mine", "Qazimoqda"), BUILD("build", "Qurmoqda"),
    SURVIVE("survive", "Survival"), PROTECT("protect", "Sizni qo'riqlamoqda"),
    FARM("farm", "Dehqonchilik qilmoqda"), FISH("fish", "Baliq ovlamoqda"), GEAR("gear", "Jihozlanmoqda"), SPAR("spar", "Siz bilan mashq qilmoqda"), SPEEDRUN("speedrun", "Speedrun"), SCOUT("scout", "Razvedkada");

    public final String key;
    public final String title;

    OrderKind(String key, String title) {
        this.key = key;
        this.title = title;
    }

    /** "stop" is accepted as another word for idle. */
    public static OrderKind parse(String s) {
        if (s == null) return null;
        String t = s.trim().toLowerCase(Locale.ROOT);
        if (t.equals("stop")) return IDLE;
        for (OrderKind k : values()) if (k.key.equals(t)) return k;
        return null;
    }
}
