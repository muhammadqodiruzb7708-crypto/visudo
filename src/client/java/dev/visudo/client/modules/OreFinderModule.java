package dev.visudo.client.modules;

import dev.visudo.core.Bearing;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.OreCatalog;
import dev.visudo.menu.CompassBar;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Looks for ores around the player once a second and lists the nearest ones on a card and on the compass bar. It does
 * not draw anything through walls and it only reads what the game already loaded. For single-player and your own server.
 */
public final class OreFinderModule extends Module {
    public record Find(int x, int y, int z, OreCatalog.Kind kind) {
    }

    private static final int MAX_FINDS = 600;
    private static volatile List<Find> finds = List.of();

    private final IntSetting radius = add(new IntSetting("radius", "Qidiruv masofasi (blok).", 32, 8, 64));
    private final BoolSetting card = add(new BoolSetting("card", "Ekranda ro'yxat kartasini ko'rsatadi.", true));
    private final BoolSetting compass = add(new BoolSetting("compass", "Kompas panelida belgilarni ko'rsatadi.", true));
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_RIGHT, Corners.ALL));
    private final EnumMap<OreCatalog.Kind, BoolSetting> kinds = new EnumMap<>(OreCatalog.Kind.class);
    private final OreScan scan = new OreScan(MAX_FINDS);

    public OreFinderModule() {
        super("ore-finder", "Atrofdagi rudalarni topib, ro'yxat va kompasda ko'rsatadi.", Category.WORLD);
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) {
            boolean on = k != OreCatalog.Kind.COAL && k != OreCatalog.Kind.COPPER && k != OreCatalog.Kind.QUARTZ;
            kinds.put(k, add(new BoolSetting(k.id, k.title + " rudasini qidiradi.", on)));
        }
        group("Rudalar", kinds.values().toArray(new BoolSetting[0]));
        showIf(card::get, corner);
    }

    public String corner() {
        return corner.get();
    }

    public boolean showCard() {
        return card.get();
    }

    public boolean showCompass() {
        return compass.get();
    }

    @Override
    protected void onEnable() {
        scan.clear();
    }

    @Override
    protected void onDisable() {
        finds = List.of();
        scan.clear();
    }

    /** Scanning is done by {@link OreScan}, a few 16-block pieces per tick. */
    @Override
    protected void onTick() {
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) scan.want(k, kinds.get(k).get());
        scan.tick(radius.get());
        finds = scan.finds();
    }

    private static double d2(Find f, double px, double py, double pz) {
        return OreScan.d2(f, px, py, pz);
    }

    /** The nearest find of each kind, for the player's current position. */
    private Map<OreCatalog.Kind, Find> nearest(double px, double py, double pz, Map<OreCatalog.Kind, Integer> counts) {
        Map<OreCatalog.Kind, Find> best = new EnumMap<>(OreCatalog.Kind.class);
        for (Find f : finds) {
            counts.merge(f.kind(), 1, Integer::sum);
            Find b = best.get(f.kind());
            if (b == null || d2(f, px, py, pz) < d2(b, px, py, pz)) best.put(f.kind(), f);
        }
        return best;
    }

    /** Rows of the card: one per kind that was found, nearest kind first. */
    public List<HudCard.Row> rows(double px, double py, double pz, double yaw) {
        Map<OreCatalog.Kind, Integer> counts = new EnumMap<>(OreCatalog.Kind.class);
        Map<OreCatalog.Kind, Find> best = nearest(px, py, pz, counts);
        List<OreCatalog.Kind> order = new ArrayList<>(best.keySet());
        order.sort((a, b) -> Double.compare(d2(best.get(a), px, py, pz), d2(best.get(b), px, py, pz)));
        List<HudCard.Row> rows = new ArrayList<>();
        for (OreCatalog.Kind k : order) {
            if (rows.size() >= 6) break;
            Find f = best.get(k);
            String where = Bearing.describe(f.x() + 0.5 - px, f.y() + 0.5 - py, f.z() + 0.5 - pz, yaw);
            rows.add(new HudCard.Row(k.title + " ×" + counts.get(k), where, k.color));
        }
        if (rows.isEmpty()) rows.add(new HudCard.Row("Hech narsa", "topilmadi", 0));
        return rows;
    }

    /** Adds one compass marker per kind of ore that was found. */
    public void markers(List<CompassBar.Marker> out, double px, double py, double pz, double yaw) {
        Map<OreCatalog.Kind, Integer> counts = new EnumMap<>(OreCatalog.Kind.class);
        for (Map.Entry<OreCatalog.Kind, Find> e : nearest(px, py, pz, counts).entrySet()) {
            Find f = e.getValue();
            double dx = f.x() + 0.5 - px, dz = f.z() + 0.5 - pz;
            double rel = Bearing.relative(Bearing.yawTo(dx, dz), yaw);
            out.add(new CompassBar.Marker(rel, e.getKey().title, e.getKey().color));
        }
    }
}
