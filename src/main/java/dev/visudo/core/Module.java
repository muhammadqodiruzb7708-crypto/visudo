package dev.visudo.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * A feature that can be switched on and off. Write a subclass, add settings with {@link #add}, override the hooks.
 * Hooks never need to catch their own exceptions: {@link Modules} does, and switches a module off if it keeps failing.
 */
public abstract class Module {
    public final String name;
    public final String description;
    public final Category category;
    private final List<Setting<?>> settings = new ArrayList<>();
    private final List<String> groups = new ArrayList<>();
    private boolean enabled;
    private int key = -1;
    private boolean favorite;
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

    /** Kam ishlatiladigan sozlamalarni menyuda pastdagi alohida bo'limga tushiradi. */
    protected final void group(String title, Setting<?>... which) {
        if (!groups.contains(title)) groups.add(title);
        for (Setting<?> s : which) s.group(title);
    }

    /** Bo'limlar, menyudagi tartibi bilan (bo'limsiz sozlamalar doim birinchi). */
    public final List<String> groups() {
        return Collections.unmodifiableList(groups);
    }

    /** Bu sozlamalar menyuda faqat shart bajarilganda ko'rinadi (qiymati baribir saqlanadi). */
    protected final void showIf(BooleanSupplier when, Setting<?>... which) {
        for (Setting<?> s : which) s.shown(when);
    }

    /** Menyuning o'zi ishlatadigan modul: ustunlarda ko'rinmaydi. */
    public boolean internal() {
        return false;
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

    /** Sevimli modullar ustunning tepasida turadi. */
    public final boolean favorite() {
        return favorite;
    }

    public final void favorite(boolean on) {
        favorite = on;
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
