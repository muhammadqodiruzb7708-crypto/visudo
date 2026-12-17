package dev.visudo.army;

import java.util.Locale;

/** The kinds of job a mission is made of. */
public enum Kind {
    MOVE("move"), ATTACK_MOVE("attack_move"), GUARD("guard"), MINE("mine"), BUILD("build");

    public final String key;

    Kind(String key) {
        this.key = key;
    }

    public static Kind parse(String s) {
        if (s == null) return null;
        String t = s.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        for (Kind k : values()) if (k.key.equals(t)) return k;
        return null;
    }

    public boolean usesBox() {
        return this == MINE || this == BUILD;
    }

    public boolean worldWork() {
        return usesBox();
    }
}
