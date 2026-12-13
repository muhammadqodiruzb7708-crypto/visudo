package dev.visudo.core;

import java.util.Locale;

/** Tells ores and tree trunks apart by block id (the part after "minecraft:"). Contains no game classes. */
public final class OreCatalog {
    public enum Kind {
        COAL("coal", "Ko'mir", 0xFF8A8A98),
        IRON("iron", "Temir", 0xFFE0B8A0),
        COPPER("copper", "Mis", 0xFFE08A5C),
        GOLD("gold", "Oltin", 0xFFFFD84A),
        REDSTONE("redstone", "Redstone", 0xFFFF5A5A),
        LAPIS("lapis", "Lapis", 0xFF5A82FF),
        DIAMOND("diamond", "Olmos", 0xFF5AF0F0),
        EMERALD("emerald", "Zumrad", 0xFF4AE67E),
        DEBRIS("ancient-debris", "Ancient debris", 0xFFC89070),
        QUARTZ("quartz", "Kvars", 0xFFF0E8E0);

        /** The setting name that switches this kind on or off. */
        public final String id;
        public final String title;
        /** Colour used on the screen (opaque ARGB). */
        public final int color;

        Kind(String id, String title, int color) {
            this.id = id;
            this.title = title;
            this.color = color;
        }
    }

    private OreCatalog() {
    }

    /** The ore kind of a block id, or null if it is not an ore. */
    public static Kind ofBlock(String path) {
        if (path == null) return null;
        String p = path.toLowerCase(Locale.ROOT);
        if (p.equals("ancient_debris")) return Kind.DEBRIS;
        if (!p.endsWith("_ore")) return null;
        p = p.substring(0, p.length() - 4);
        if (p.startsWith("deepslate_")) p = p.substring(10);
        else if (p.startsWith("nether_")) p = p.substring(7);
        switch (p) {
            case "coal": return Kind.COAL;
            case "iron": return Kind.IRON;
            case "copper": return Kind.COPPER;
            case "gold": return Kind.GOLD;
            case "redstone": return Kind.REDSTONE;
            case "lapis": return Kind.LAPIS;
            case "diamond": return Kind.DIAMOND;
            case "emerald": return Kind.EMERALD;
            case "quartz": return Kind.QUARTZ;
            default: return null;
        }
    }

    /** True for the trunk of a tree (not stripped, not planks). */
    public static boolean isLog(String path) {
        if (path == null) return false;
        String p = path.toLowerCase(Locale.ROOT);
        if (p.startsWith("stripped_")) return false;
        return p.endsWith("_log") || p.endsWith("_stem");
    }
}
