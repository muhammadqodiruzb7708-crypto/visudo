package dev.visudo.client.modules;

import dev.visudo.client.gui.View;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;

/**
 * Draws a frame around creatures on the screen, so you see where they are through walls. It is a picture laid over the
 * game (see {@code Overlay}): no entity is changed, nothing is sent, and the game's slow outline effect is not used, so
 * the range is not tied to the game's entity draw distance and the cost is a few rectangles per creature. Creatures of
 * your army (UFQ_...) get their own colour.
 */
public final class EspModule extends Module {
    public static final String CORNERS = "Burchak", BOX = "Quti";
    private final BoolSetting players = add(new BoolSetting("players", "O'yinchilarni ajratib ko'rsatadi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni ajratib ko'rsatadi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarni ajratib ko'rsatadi.", false));
    private final BoolSetting items = add(new BoolSetting("items", "Yerdagi buyumlarni ajratib ko'rsatadi.", false));
    private final BoolSetting allies = add(new BoolSetting("army", "O'z armiyangizdagi birliklarni (UFQ_) ajratib ko'rsatadi.", true));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok). O'yin serveri ko'rsatgan maxluqlargina ko'rinadi.", 128, 8, 256));
    private final IntSetting count = add(new IntSetting("count", "Eng yaqin nechta nishon ajratiladi (kamroq = tezroq).", 40, 1, 100));
    private final BoolSetting health = add(new BoolSetting("health", "Quti yonida jon chizig'ini ko'rsatadi.", true));
    private final ChoiceSetting style = add(new ChoiceSetting("style", "Ramka ko'rinishi: burchaklar yoki to'liq quti.", CORNERS, CORNERS, BOX));
    private int shown;

    public EspModule() {
        super("esp", "Maxluqlarni devor ortidan ham ramka bilan ajratadi (uzoqdan, FPS'ga yengil).", Category.RENDER);
    }

    public boolean wants(int kind) {
        return switch (kind) {
            case View.PLAYER -> players.get();
            case View.HOSTILE -> hostile.get();
            case View.PASSIVE -> passive.get();
            case View.ITEM -> items.get();
            case View.ALLY -> allies.get();
            default -> false;
        };
    }

    public double range() {
        return range.get();
    }

    public int count() {
        return count.get();
    }

    public boolean health() {
        return health.get();
    }

    public boolean corners() {
        return CORNERS.equals(style.get());
    }

    /** How many frames were drawn in the last frame. */
    public int shown() {
        return shown;
    }

    public void shown(int n) {
        shown = n;
    }

    @Override
    protected void onDisable() {
        shown = 0;
    }
}
