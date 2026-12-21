package dev.visudo.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A feature that can be switched on and off. Write a subclass, add settings with {@link #add}, override the hooks.
 * Hooks never need to catch their own exceptions: {@link Modules} does, and switches a module off if it keeps failing.
 */
public abstract class Module {
    public final String name;
    public final String description;
    public final Category category;
    private final List<Setting<?>> settings = new ArrayList<>();
    // volatile: the army web page and the render thread read these while the game thread changes them
    private volatile boolean enabled;
    private volatile int key = -1;
    private double tickNanos;

    protected Module(String name, String description, Category category) {
        this.name = name;
        this.description = description;
        this.category = category;
    }

    protected final <S extends Setting<?>> S add(S setting) {
        for (Setting<?> s : settings) if (s.name.equals(setting.name)) throw new IllegalArgumentException("duplicate setting " + setting.name);
        settings.add(setting);
        return setting;
    }

    public final List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    public final Setting<?> setting(String settingName) {
        for (Setting<?> s : settings) if (s.name.equalsIgnoreCase(settingName)) return s;
        return null;
    }

    public final boolean isEnabled() {
        return enabled;
    }

    final void enabled(boolean on) {
        enabled = on;
        if (!on) tickNanos = 0;
    }

    /** Average time one onTick takes, in milliseconds (smoothed over about 20 ticks; 0 while the module is off). */
    public final double avgTickMillis() {
        return tickNanos / 1e6;
    }

    final void recordTick(long nanos) {
        tickNanos = tickNanos == 0 ? nanos : tickNanos * 0.95 + nanos * 0.05;
    }

    /** The GLFW key code that toggles this module, or -1 when none is set. */
    public final int key() {
        return key;
    }

    final void key(int code) {
        key = code < 0 ? -1 : code;
    }

    /** False for modules that must never start by themselves when the game opens. */
    public boolean persistEnabled() {
        return true;
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    /** Once per game tick (20 per second) while enabled. */
    protected void onTick() {
    }
}
