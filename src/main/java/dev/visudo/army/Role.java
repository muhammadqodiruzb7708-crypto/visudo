package dev.visudo.army;

import java.util.List;
import java.util.Locale;

/** What a unit is good at. */
public enum Role {
    SOLDIER("soldier", "Askar", 12),
    ARCHER("archer", "O'qchi", 18),
    WORKER("worker", "Ishchi", 0);

    public final String key;
    public final String title;
    /** How far (blocks) a unit of this role notices an enemy by itself. */
    public final int aggro;

    Role(String key, String title, int aggro) {
        this.key = key;
        this.title = title;
        this.aggro = aggro;
    }

    /** The role for a word ("soldier", "Askar", ...), or null. */
    public static Role parse(String s) {
        if (s == null) return null;
        String t = s.trim().toLowerCase(Locale.ROOT);
        for (Role r : values()) if (r.key.equals(t) || r.title.toLowerCase(Locale.ROOT).equals(t)) return r;
        return null;
    }

    public boolean fights() {
        return this != WORKER;
    }

    /** Roles that may stand in for this one when a job failed once. */
    public List<Role> fallbacks() {
        return switch (this) {
            case SOLDIER -> List.of(ARCHER);
            case ARCHER -> List.of(SOLDIER);
            case WORKER -> List.of();
        };
    }
}
