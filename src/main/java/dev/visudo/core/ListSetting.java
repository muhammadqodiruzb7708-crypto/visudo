package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.function.Supplier;

/** Ro'yxati o'yin davomida o'zgaradigan tanlov: fayllar, belgilangan joylar, botlar. */
public final class ListSetting extends Setting<String> {
    private final Supplier<List<String>> options;
    private final String empty;

    /** {@code empty} - ro'yxat bo'sh paytda ko'rinadigan yozuv. */
    public ListSetting(String name, String description, String empty, Supplier<List<String>> options) {
        super(name, description, "");
        this.options = options;
        this.empty = empty;
    }

    /** Tanlangan qiymat. U ro'yxatdan yo'qolgan bo'lsa birinchisi, ro'yxat bo'sh bo'lsa "". */
    @Override
    public String get() {
        List<String> all = options.get();
        return all.contains(value) ? value : all.isEmpty() ? "" : all.get(0);
    }

    /** Menyuda ko'rsatiladigan yozuv. */
    public String shown() {
        String v = get();
        return v.isEmpty() ? empty : v;
    }

    public void cycle(int direction) {
        List<String> all = options.get();
        if (all.isEmpty()) return;
        value = all.get(Math.floorMod(all.indexOf(get()) + (direction < 0 ? -1 : 1), all.size()));
    }

    @Override
    protected boolean valid(String v) {
        return true;
    }

    @Override
    public boolean parse(String text) {
        for (String o : options.get()) {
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
        return e != null && e.isJsonPrimitive() && set(e.getAsString());
    }
}
