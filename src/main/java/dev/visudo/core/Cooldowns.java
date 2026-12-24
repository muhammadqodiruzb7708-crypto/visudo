package dev.visudo.core;

import java.util.HashMap;
import java.util.Map;

/** Remembers which things were handled lately, so a module does not do the same thing to them again at once. */
public final class Cooldowns<K> {
    private final Map<K, Long> until = new HashMap<>();

    public void start(K key, long now, long ticks) {
        until.put(key, now + ticks);
    }

    public boolean active(K key, long now) {
        Long end = until.get(key);
        if (end == null) return false;
        if (now < end) return true;
        until.remove(key);
        return false;
    }

    public void clear() {
        until.clear();
    }
}
