package dev.visudo.client.modules;

import net.minecraft.world.level.Level;

/** Short names for the dimension the player is in (used by waypoints and the coordinates card). */
final class Dim {
    private Dim() {
    }

    static String of(Level level) {
        if (level == null) return "other";
        if (level.dimension() == Level.OVERWORLD) return "overworld";
        if (level.dimension() == Level.NETHER) return "nether";
        if (level.dimension() == Level.END) return "end";
        return "other";
    }
}
