package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Bearing;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;

/** A small card with the player's position and the way they face. The drawing is done by the HUD. */
public final class CoordinatesHudModule extends Module {
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_LEFT, Corners.ALL));
    private final BoolSetting facing = add(new BoolSetting("facing", "Qaysi tomonga qarayotganingizni ko'rsatadi.", true));
    private final BoolSetting nether = add(new BoolSetting("nether", "Nether va oddiy dunyo koordinatasini ham ko'rsatadi (8 ga bo'lib).", true));

    public CoordinatesHudModule() {
        super("coordinates", "Ekranda koordinata va qarash yo'nalishini ko'rsatadi.", Category.RENDER);
    }

    public String corner() {
        return corner.get();
    }

    /** The card's rows for a player at (x, y, z) looking along yaw, in dimension {@code dim} (see {@link Dim}). */
    public List<HudCard.Row> rows(double x, double y, double z, double yaw, String dim) {
        List<HudCard.Row> rows = new ArrayList<>();
        rows.add(new HudCard.Row("XYZ", fmt(x) + "  " + fmt(y) + "  " + fmt(z), 0));
        if (facing.get()) {
            long deg = Math.round(((Bearing.wrap(yaw) + 180) % 360 + 360) % 360);
            rows.add(new HudCard.Row("Qarash", Bearing.cardinalName(yaw) + "  " + deg + "°", 0));
        }
        if (nether.get() && dim.equals("overworld")) {
            rows.add(new HudCard.Row("Nether", fmt(x / 8) + "  " + fmt(z / 8), 0xFFFF9A6B));
        } else if (nether.get() && dim.equals("nether")) {
            rows.add(new HudCard.Row("Oddiy dunyo", fmt(x * 8) + "  " + fmt(z * 8), 0xFF7BD88F));
        }
        return rows;
    }

    private static String fmt(double v) {
        return Long.toString((long) Math.floor(v));
    }
}
