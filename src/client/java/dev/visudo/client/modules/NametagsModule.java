package dev.visudo.client.modules;

import dev.visudo.client.gui.View;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;

/**
 * Writes the name, health and distance above creatures on the screen. It is a picture laid over the game (see
 * {@code Overlay}); the creatures themselves are not renamed, so it works at any distance the game has them loaded and
 * nothing is left behind when it is switched off.
 */
public final class NametagsModule extends Module {
    private final BoolSetting players = add(new BoolSetting("players", "O'yinchilar nomini yozadi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlar nomini yozadi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlar nomini yozadi.", true));
    private final BoolSetting health = add(new BoolSetting("health", "Nom yonida joni (hp) ham yoziladi.", true));
    private final BoolSetting distance = add(new BoolSetting("distance", "Nom yonida masofani (m) ham yozadi.", true));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok).", 96, 8, 256));
    private final IntSetting count = add(new IntSetting("count", "Eng yaqin nechta nishonga yoziladi (kamroq = tezroq).", 16, 1, 40));
    private int shown;

    public NametagsModule() {
        super("nametags", "Maxluqlar tepasida nomi, joni va masofasini ko'rsatadi (uzoqdan ham).", Category.RENDER);
        group("Kimlar", players, hostile, passive);
    }

    public boolean wants(int kind) {
        return switch (kind) {
            case View.PLAYER, View.ALLY -> players.get();
            case View.HOSTILE -> hostile.get();
            case View.PASSIVE -> passive.get();
            default -> false;
        };
    }

    public boolean health() {
        return health.get();
    }

    public boolean distance() {
        return distance.get();
    }

    public double range() {
        return range.get();
    }

    public int count() {
        return count.get();
    }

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
