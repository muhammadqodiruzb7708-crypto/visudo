package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public final class DoubleSetting extends Setting<Double> {
    public final double min, max;

    public DoubleSetting(String name, String description, double defaultValue, double min, double max) {
        super(name, description, defaultValue);
        if (!(min <= max) || !(defaultValue >= min && defaultValue <= max)) throw new IllegalArgumentException(name);
        this.min = min;
        this.max = max;
    }

    @Override
    protected boolean valid(Double v) {
        return !v.isNaN() && v >= min && v <= max;
    }

    @Override
    public boolean parse(String text) {
        try {
            return set(Double.parseDouble(text.trim()));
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
        return set(e.getAsDouble());
    }

    @Override
    public String describe() {
        return value + " (" + min + ".." + max + ")";
    }
}
