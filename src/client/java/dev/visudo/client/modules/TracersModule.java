package dev.visudo.client.modules;

import dev.visudo.client.gui.View;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;

/**
 * Draws a thin line on the screen from the bottom (or the middle) to every creature near you. A creature that is off
 * the screen or behind you gets a dot at the edge, in its direction. It is a picture laid over the game (see
 * {@code Overlay}): the world is not changed and nothing is sent. It follows the field of view the game is really using,
 * so the lines stay on the creatures while you sprint.
 */
public final class TracersModule extends Module {
    public static final String BOTTOM = "Pastdan", CENTER = "Markazdan";
    private final BoolSetting players = add(new BoolSetting("players", "O'yinchilarga chiziq tortadi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarga chiziq tortadi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarga chiziq tortadi.", false));
    private final BoolSetting items = add(new BoolSetting("items", "Yerdagi buyumlarga chiziq tortadi.", false));
    private final BoolSetting allies = add(new BoolSetting("army", "O'z armiyangizdagi birliklarga chiziq tortadi.", false));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok).", 128, 8, 256));
    private final IntSetting count = add(new IntSetting("count", "Eng yaqin nechta nishonga chiziq tortiladi.", 8, 1, 16));
    private final DoubleSetting width = add(new DoubleSetting("width", "Chiziq qalinligi.", 1.5, 0.5, 4.0));
    private final ChoiceSetting from = add(new ChoiceSetting("from", "Chiziq ekranning qayerdan boshlanadi.", BOTTOM, BOTTOM, CENTER));
    private int shown;

    public TracersModule() {
        super("tracers", "Atrofdagi maxluqlarga ekranda chiziq tortadi (dunyoga tegmaydi).", Category.RENDER);
        group("Kimlar", players, hostile, passive, items, allies);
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

    public double width() {
        return width.get();
    }

    public boolean fromBottom() {
        return BOTTOM.equals(from.get());
    }

    /** How many lines were drawn in the last frame. */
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
