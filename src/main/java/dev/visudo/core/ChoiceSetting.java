package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;

/** One value out of a fixed list of words, such as a screen corner. */
public final class ChoiceSetting extends Setting<String> {
    public final List<String> options;

    public ChoiceSetting(String name, String description, String defaultValue, String... options) {
        super(name, description, defaultValue);
        if (options.length == 0 || !List.of(options).contains(defaultValue)) throw new IllegalArgumentException(name);
        this.options = List.of(options);
    }

    private java.util.function.Function<String, int[]> swatches;

    /** Variantlar rang bo'lsa, menyuda nomlari o'rniga rangli doirachalar chiqadi. */
    public ChoiceSetting swatches(java.util.function.Function<String, int[]> of) {
        swatches = of;
        return this;
    }

    public int[] swatch(int index) {
        return swatches == null || index < 0 || index >= options.size() ? null : swatches.apply(options.get(index));
    }

    @Override
    protected boolean valid(String v) {
        return options.contains(v);
    }

    /** Position of the current value in the list. */
    public int index() {
        return options.indexOf(value);
    }

    /** Moves to the next (1) or previous (-1) value, wrapping around. */
    public void cycle(int direction) {
        int n = options.size();
        value = options.get(Math.floorMod(index() + (direction < 0 ? -1 : 1), n));
    }

    @Override
    public boolean parse(String text) {
        if (text == null) return false;
        for (String o : options) {
            if (o.equalsIgnoreCase(text.trim())) {
                value = o;
                return true;
            }
        }
        return false;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value);
    }

    @Override
    public boolean fromJson(JsonElement e) {
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) return false;
        return set(e.getAsString());
    }

    @Override
    public String describe() {
        return value + " (" + String.join(" / ", options) + ")";
    }
}
