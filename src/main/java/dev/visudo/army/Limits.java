package dev.visudo.army;

import java.util.function.Predicate;

/** What a plan may ask for. Plans come from the web page or from an AI, so everything is checked against these. */
public record Limits(double originX, double originZ, int maxDistance, int minY, int maxY,
                     int maxVolume, int maxEdge, int maxJobs, int maxParts, Predicate<String> blockOk) {
    public static Limits defaults(double ox, double oz) {
        return new Limits(ox, oz, 160, -64, 319, 20000, 64, 40, 8, id -> id != null && !id.isBlank());
    }

    public boolean near(double x, double z) {
        return Math.hypot(x - originX, z - originZ) <= maxDistance;
    }

    public Limits withBlocks(Predicate<String> ok) {
        return new Limits(originX, originZ, maxDistance, minY, maxY, maxVolume, maxEdge, maxJobs, maxParts, ok);
    }
}
