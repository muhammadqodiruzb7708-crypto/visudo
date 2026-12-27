package dev.visudo.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;

/** Menyudagi tugma: qiymat saqlamaydi, bosilganda ish bajaradi. Modul o'chiq bo'lsa ham bosiladi. */
public final class ActionSetting extends Setting<String> {
    private final Runnable action;

    public ActionSetting(String name, String description, Runnable action) {
        super(name, description, "");
        this.action = action;
    }

    /** Ishni bajaradi; undagi xato o'yinni yiqitmaydi, o'yinchiga xabar bo'lib chiqadi. */
    public void run() {
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException e) {
            Notices.add(e.getMessage() == null ? "Bajarilmadi" : e.getMessage(), true);
        }
    }

    @Override
    protected boolean valid(String v) {
        return v.isEmpty();
    }

    /** Buyruq orqali: istalgan qiymat tugmani bosadi. */
    @Override
    public boolean parse(String text) {
        run();
        return true;
    }

    @Override
    public JsonElement toJson() {
        return JsonNull.INSTANCE;
    }

    @Override
    public boolean fromJson(JsonElement e) {
        return true;
    }

    @Override
    public String describe() {
        return "(tugma)";
    }
}
