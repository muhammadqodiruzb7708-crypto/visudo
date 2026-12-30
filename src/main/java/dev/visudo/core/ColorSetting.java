package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.Locale;

/** Rang (shaffof emas). Menyuda tus, to'yinganlik va yorug'lik chiziqlari bilan tanlanadi, faylda "#RRGGBB". */
public final class ColorSetting extends Setting<Integer> {
    private Runnable changed = () -> { };

    public ColorSetting(String name, String description, int rgb) {
        super(name, description, 0xFF000000 | rgb);
    }

    /** Foydalanuvchi rangni qo'lda o'zgartirganda chaqiriladi. */
    public ColorSetting onPick(Runnable r) {
        changed = r;
        return this;
    }

    /** Menyudan tanlash. */
    public void pick(int argb) {
        int c = 0xFF000000 | argb;
        if (c == value) return;
        value = c;
        changed.run();
    }

    @Override
    protected boolean valid(Integer v) {
        return v >>> 24 == 255;
    }

    @Override
    public void reset() {
        pick(defaultValue);
    }

    public String hex() {
        return String.format(Locale.ROOT, "#%06X", value & 0xFFFFFF);
    }

    @Override
    public boolean parse(String text) {
        String t = text == null ? "" : text.trim();
        if (t.startsWith("#")) t = t.substring(1);
        if (!t.matches("[0-9a-fA-F]{6}")) return false;
        value = 0xFF000000 | Integer.parseInt(t, 16);
        return true;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(hex());
    }

    @Override
    public boolean fromJson(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString() && parse(e.getAsString());
    }

    @Override
    public String describe() {
        return hex();
    }
}
