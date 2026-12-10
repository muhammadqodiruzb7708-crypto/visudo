package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class IntSetting extends Setting<Integer> {
    public final int min, max;

    public IntSetting(String name, String description, int defaultValue, int min, int max) {
        super(name, description, defaultValue);
        if (min > max || defaultValue < min || defaultValue > max) throw new IllegalArgumentException(name);
        this.min = min;
        this.max = max;
    }

    @Override
    protected boolean valid(Integer v) {
        return v >= min && v <= max;
    }

    @Override
    public boolean parse(String text) {
        try {
            return set(Integer.parseInt(text.trim()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean fromJson(JsonElement e) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return false;
        double d = e.getAsDouble();
        return d == Math.rint(d) && set((int) d);
    }

    @Override
    public String describe() {
        return value + " (" + min + ".." + max + ")";
    }
}
