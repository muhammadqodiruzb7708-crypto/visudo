package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.OreCatalog;
import dev.visudo.core.Palette;
import java.util.EnumMap;
import java.util.List;

/**
 * Shows the ores around you through stone and walls: frames over the screen where the loaded ore blocks are, and, in the
 * see-through mode, only the chosen blocks are drawn at all. The change is in what this client draws; nothing is sent to
 * the server. For single-player and your own server.
 */
public final class XrayModule extends Module {
    public static final String BOX = "Quti", WIRE = "3D quti", GLOW = "Nur", DOT = "Nuqta";
    private static final int MAX_FINDS = 900;

    private final IntSetting radius = add(new IntSetting("radius", "Qidiruv masofasi (blok).", 32, 8, 64));
    private final IntSetting limit = add(new IntSetting("limit", "Bir vaqtda ko'rsatiladigan eng ko'p ruda (kamroq = tezroq).", 120, 10, 400));
    private final ChoiceSetting style = add(new ChoiceSetting("style", "Ko'rinish: quti, 3D quti (qirralari bilan), nur (yorug' hoshiya) yoki nuqta.", BOX, BOX, WIRE, GLOW, DOT));
    private final ChoiceSetting color = add(new ChoiceSetting("color", "Rang: Standart - har ruda o'z rangida; Kamalak - o'zgarib turadi.", Palette.DEFAULT, Palette.NAMES).swatches(n -> Palette.stops(n, 0xC9C9D2)));
    private final BoolSetting fade = add(new BoolSetting("fade", "Uzoqdagi rudalar xiraroq ko'rinadi.", true));
    private final BoolSetting pulse = add(new BoolSetting("pulse", "Ramkalar yonib-o'chib turadi.", false));
    private final EnumMap<OreCatalog.Kind, BoolSetting> kinds = new EnumMap<>(OreCatalog.Kind.class);
    private final BoolSetting solid = add(new BoolSetting("shaffof", "Ruda bo'lmagan bloklar umuman ko'rinmaydi (Sodium bilan ishlamaydi).", true));
    private final BoolSetting useful = add(new BoolSetting("foydali-bloklar", "Shaffof rejimda sandiq, pech, spawner va portal ramkasi ham ko'rinadi.", true));
    private java.util.Set<net.minecraft.world.level.block.Block> applied;
    private java.util.Set<net.minecraft.world.level.block.Block> wanted;
    private int wantedKey;
    private final OreScan scan = new OreScan(MAX_FINDS);
    private int shown;

    public XrayModule() {
        super("xray", "Rudalarni tosh va devor ortidan ko'rsatadi; shaffof rejimda boshqa bloklar yashiriladi.", Category.RENDER);
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) {
            boolean on = k != OreCatalog.Kind.COAL && k != OreCatalog.Kind.COPPER && k != OreCatalog.Kind.QUARTZ;
            kinds.put(k, add(new BoolSetting(k.id, k.title + " rudasini ko'rsatadi.", on)));
        }
        group("Rudalar", kinds.values().toArray(new BoolSetting[0]));
    }

    public List<OreFinderModule.Find> finds() {
        return scan.finds();
    }

    public int radius() {
        return radius.get();
    }

    public int limit() {
        return limit.get();
    }

    public String style() {
        return style.get();
    }

    public boolean fade() {
        return fade.get();
    }

    public boolean pulse() {
        return pulse.get();
    }

    /** The frame colour (0xRRGGBB) of an ore: its own colour, or the one picked in the settings. */
    public int rgb(int oreColor, double seconds, double phase) {
        return Palette.rgb(color.get(), oreColor, seconds, phase, 1.0);
    }

    /** How many frames were drawn in the last frame. */
    public int shown() {
        return shown;
    }

    public void shown(int n) {
        shown = n;
    }

    @Override
    protected void onEnable() {
        scan.clear();
    }

    @Override
    protected void onDisable() {
        scan.clear();
        shown = 0;
        apply(null);
    }

    /** Hands the set to the mesher and rebuilds the chunks, only when it changed. */
    private void apply(java.util.Set<net.minecraft.world.level.block.Block> set) {
        if (java.util.Objects.equals(set, applied)) return;
        applied = set;
        dev.visudo.client.XrayFilter.visible = set;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        mc.smartCull = set == null;
        if (mc.levelRenderer != null) mc.levelRenderer.allChanged();
    }

    /** The set is built from the whole block registry, so it is kept until a setting that shapes it changes. */
    private java.util.Set<net.minecraft.world.level.block.Block> cachedBlocks() {
        int key = useful.get() ? 1 : 0;
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) key = key * 2 + (kinds.get(k).get() ? 1 : 0);
        if (wanted == null || key != wantedKey) {
            wanted = wantedBlocks();
            wantedKey = key;
        }
        return wanted;
    }

    private java.util.Set<net.minecraft.world.level.block.Block> wantedBlocks() {
        java.util.Set<net.minecraft.world.level.block.Block> set = new java.util.HashSet<>();
        for (net.minecraft.world.level.block.Block b : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            String path = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
            OreCatalog.Kind k = OreCatalog.ofBlock(path);
            boolean extra = useful.get() && (path.endsWith("chest") || path.endsWith("spawner") || path.endsWith("furnace")
                || path.equals("end_portal_frame") || path.equals("barrel") || path.equals("vault"));
            if (k != null && kinds.get(k).get() || extra) set.add(b);
        }
        return java.util.Set.copyOf(set);
    }

    @Override
    protected void onTick() {
        for (OreCatalog.Kind k : OreCatalog.Kind.values()) scan.want(k, kinds.get(k).get());
        scan.tick(radius.get());
        apply(solid.get() ? cachedBlocks() : null);
    }
}
