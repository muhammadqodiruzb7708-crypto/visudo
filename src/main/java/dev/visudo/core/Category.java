package dev.visudo.core;

/** Where a module is listed. */
public enum Category {
    COMBAT("Combat"), RENDER("Render"), MOVEMENT("Movement"), PLAYER("Player"), WORLD("World"), MISC("Misc"), AUTOPILOT("Autopilot");

    public final String title;

    Category(String title) {
        this.title = title;
    }
}
