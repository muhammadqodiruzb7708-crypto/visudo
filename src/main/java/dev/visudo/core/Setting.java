package dev.visudo.core;

import com.google.gson.JsonElement;
import java.util.function.BooleanSupplier;

/** One named option of a module. Knows how to read itself from text (commands) and from JSON (the config file). */
public abstract class Setting<T> {
    public final String name;
    public final String description;
    public final T defaultValue;
    protected T value;
    private String group = "";
    private BooleanSupplier shown = () -> true;

    protected Setting(String name, String description, T defaultValue) {
        this.name = name;
        this.description = description;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    /** Menyudagi bo'lim nomi; bo'sh bo'lsa eng tepada turadi. */
    public final String group() {
        return group;
    }

    final void group(String title) {
        group = title;
    }

    final void shown(BooleanSupplier when) {
        shown = when;
    }

    /** Menyuda hozir ko'rinishi kerakmi: boshqa sozlamaga bog'liq qatorlar keraksiz paytda yashirinadi. */
    public final boolean visible() {
        try {
            return shown.getAsBoolean();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Asl qiymatidan o'zgartirilganmi. */
    public boolean changed() {
        return !value.equals(defaultValue);
    }

    public T get() {
        return value;
    }

    /** Returns false (and keeps the old value) when the new value is not allowed. */
    public boolean set(T v) {
        if (v == null || !valid(v)) return false;
        value = v;
        return true;
    }

    public void reset() {
        value = defaultValue;
    }

    protected abstract boolean valid(T v);

    /** Reads a value typed by the user. */
    public abstract boolean parse(String text);

    public abstract JsonElement toJson();

    /** Reads a value from the config file. */
    public abstract boolean fromJson(JsonElement e);

    /** Short text for the user, such as "3 (1..10)". */
    public String describe() {
        return String.valueOf(value);
    }
}
