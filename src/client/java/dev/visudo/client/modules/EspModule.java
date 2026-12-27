package dev.visudo.client.modules;

import dev.visudo.client.gui.View;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Palette;

/**
 * Draws a frame around creatures on the screen, so you see where they are through walls. It is a picture laid over the
 * game (see {@code Overlay}): no entity is changed, nothing is sent, and the game's slow outline effect is not used, so
 * the range is not tied to the game's entity draw distance and the cost is a few rectangles per creature. Creatures of
 * your army (UFQ_...) get their own colour.
 */
public final class EspModule extends Module {
    public static final String CORNERS = "Burchak", BOX = "Quti", WIRE = "3D quti", GLOW = "Nur", FILL = "To'ldirish";
    public static final String ANIM_NONE = "Yo'q", ANIM_PULSE = "Pulsatsiya", ANIM_SCAN = "Skaner", ANIM_WAVE = "To'lqin";
    private final BoolSetting players = add(new BoolSetting("players", "O'yinchilarni ajratib ko'rsatadi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni ajratib ko'rsatadi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarni ajratib ko'rsatadi.", false));
    private final BoolSetting items = add(new BoolSetting("items", "Yerdagi buyumlarni ajratib ko'rsatadi.", false));
    private final BoolSetting allies = add(new BoolSetting("army", "O'z armiyangizdagi birliklarni (UFQ_) ajratib ko'rsatadi.", true));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok). O'yin serveri ko'rsatgan maxluqlargina ko'rinadi.", 128, 8, 256));
    private final IntSetting count = add(new IntSetting("count", "Eng yaqin nechta nishon ajratiladi (kamroq = tezroq).", 40, 1, 100));
    private final BoolSetting health = add(new BoolSetting("health", "Quti yonida jon chizig'ini ko'rsatadi.", true));
    private final ChoiceSetting style = add(new ChoiceSetting("style",
        "Ko'rinish: burchaklar, quti, 3D quti (qirralari bilan), nur (yorug' hoshiya) yoki to'ldirilgan quti.", CORNERS, CORNERS, BOX, WIRE, GLOW, FILL));
    private final ChoiceSetting anim = add(new ChoiceSetting("animation",
        "Harakat: pulsatsiya (yonib-o'chish), skaner (yuqoridan pastga o'tuvchi chiziq) yoki to'lqin (burchaklar nafas oladi).", ANIM_NONE, ANIM_NONE, ANIM_PULSE, ANIM_SCAN, ANIM_WAVE));
    private final ChoiceSetting colorPlayers = add(new ChoiceSetting("color-players", "O'yinchilar rangi (Kamalak - o'zgarib turadi, Jon - jonga qarab).", Palette.DEFAULT, Palette.NAMES).swatches(n -> Palette.stops(n, View.color(View.PLAYER))));
    private final ChoiceSetting colorHostile = add(new ChoiceSetting("color-hostile", "Dushmanlar rangi.", Palette.DEFAULT, Palette.NAMES).swatches(n -> Palette.stops(n, View.color(View.HOSTILE))));
    private final ChoiceSetting colorPassive = add(new ChoiceSetting("color-passive", "Tinch hayvonlar rangi.", Palette.DEFAULT, Palette.NAMES).swatches(n -> Palette.stops(n, View.color(View.PASSIVE))));
    private final ChoiceSetting colorItems = add(new ChoiceSetting("color-items", "Buyumlar rangi.", Palette.DEFAULT, Palette.NAMES).swatches(n -> Palette.stops(n, View.color(View.ITEM))));
    private final ChoiceSetting colorArmy = add(new ChoiceSetting("color-army", "Armiya birliklari rangi.", Palette.DEFAULT, Palette.NAMES).swatches(n -> Palette.stops(n, View.color(View.ALLY))));
    private int shown;

    public EspModule() {
        super("esp", "Maxluqlarni devor ortidan ham ramka bilan ajratadi (uzoqdan, FPS'ga yengil).", Category.RENDER);
        group("Kimlar", players, hostile, passive, items, allies);
        group("Ranglar", colorPlayers, colorHostile, colorPassive, colorItems, colorArmy);
        showIf(players::get, colorPlayers);
        showIf(hostile::get, colorHostile);
        showIf(passive::get, colorPassive);
        showIf(items::get, colorItems);
        showIf(allies::get, colorArmy);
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

    /** One of CORNERS, BOX, WIRE, GLOW, FILL. */
    public String style() {
        return style.get();
    }

    /** One of ANIM_NONE, ANIM_PULSE, ANIM_SCAN, ANIM_WAVE. */
    public String animation() {
        return anim.get();
    }

    /**
     * The colour (0xRRGGBB) of a creature of this kind.
     *
     * @param health  0..1 (for the "Jon" colour)
     * @param seconds animation clock
     * @param phase   0..1, different for each creature
     */
    public int rgb(int kind, double health, double seconds, double phase) {
        ChoiceSetting c = switch (kind) {
            case View.PLAYER -> colorPlayers;
            case View.HOSTILE -> colorHostile;
            case View.PASSIVE -> colorPassive;
            case View.ITEM -> colorItems;
            case View.ALLY -> colorArmy;
            default -> null;
        };
        return Palette.rgb(c == null ? Palette.DEFAULT : c.get(), View.color(kind), seconds, phase, health);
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
