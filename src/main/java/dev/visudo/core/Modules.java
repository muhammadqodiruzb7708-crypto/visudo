package dev.visudo.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** All modules, and the only place that switches them on and off or runs their hooks. */
public final class Modules {
    private static final List<Module> ALL = new CopyOnWriteArrayList<>();
    /** The same modules by lower case name, so a lookup does not walk the whole list. */
    private static final Map<String, Module> BY_NAME = new ConcurrentHashMap<>();
    private static volatile Runnable onChange;

    private Modules() {
    }

    public static void register(Module m) {
        if (BY_NAME.putIfAbsent(m.name.toLowerCase(Locale.ROOT), m) != null) throw new IllegalArgumentException("duplicate module " + m.name);
        ALL.add(m);
    }

    public static List<Module> all() {
        return Collections.unmodifiableList(ALL);
    }

    public static Module get(String name) {
        return name == null ? null : BY_NAME.get(name.toLowerCase(Locale.ROOT));
    }

    public static List<Module> inCategory(Category c) {
        List<Module> out = new ArrayList<>();
        for (Module m : ALL) if (m.category == c) out.add(m);
        return out;
    }

    /** Called after any module is switched on or off (the game saves the config here). */
    public static void onChange(Runnable r) {
        onChange = r;
    }

    /** Tells the game that something worth saving changed (a setting, for example). */
    public static void notifyChanged() {
        Runnable r = onChange;
        if (r != null) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    /** Sets the key that toggles a module (-1 clears it) and tells the game to save. */
    public static void setKey(Module m, int key) {
        if (m.key() == key || (key < 0 && m.key() < 0)) return;
        m.key(key);
        Runnable r = onChange;
        if (r != null) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean toggle(Module m) {
        return setEnabled(m, !m.isEnabled());
    }

    /**
     * Switches a module on or off. Returns false if switching on failed; the module is then left off.
     * A failing onDisable is reported but the module still ends up off.
     */
    public static boolean setEnabled(Module m, boolean on) {
        if (m.isEnabled() == on) return true;
        boolean ok = true;
        if (on) {
            m.enabled(true);
            Safe.forget(m);
            try {
                m.onEnable();
            } catch (OutOfMemoryError oom) {
                m.enabled(false);
                throw oom;
            } catch (Throwable t) {
                m.enabled(false);
                try {
                    m.onDisable();
                } catch (Throwable ignored) {
                }
                Safe.failed(m, "onEnable", t);
                ok = false;
            }
        } else {
            m.enabled(false);
            try {
                m.onDisable();
            } catch (OutOfMemoryError oom) {
                throw oom;
            } catch (Throwable t) {
                Safe.failed(m, "onDisable", t);
            }
        }
        Runnable r = onChange;
        if (r != null) {
            try {
                r.run();
            } catch (Throwable ignored) {
            }
        }
        return ok;
    }

    /** Runs onTick of every enabled module. */
    public static void tick() {
        for (Module m : ALL) {
            if (!m.isEnabled()) continue;
            try {
                long t0 = System.nanoTime();
                m.onTick();
                m.recordTick(System.nanoTime() - t0);
            } catch (OutOfMemoryError oom) {
                throw oom;
            } catch (Throwable t) {
                Safe.failed(m, "onTick", t);
            }
        }
    }

    /** For tests. */
    static void clear() {
        ALL.clear();
        BY_NAME.clear();
        onChange = null;
    }
}
