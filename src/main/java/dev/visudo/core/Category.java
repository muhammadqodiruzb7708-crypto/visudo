package dev.visudo.core;

/** Where a module is listed. */
public enum Category {
    AUTOPILOT("Botlar"), COMBAT("Combat"), RENDER("Render"), MOVEMENT("Movement"), PLAYER("Player"), WORLD("World"), MISC("Misc");

    public final String title;

    Category(String title) {
        this.title = title;
    }
}
