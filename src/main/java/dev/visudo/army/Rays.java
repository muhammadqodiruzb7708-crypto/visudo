package dev.visudo.army;

/** Picks what a player is looking at out of a list of points, with plain maths. */
public final class Rays {
    private Rays() {
    }

    /**
     * Index of the point nearest along the ray that lies within {@code radius} of it, or -1. The direction needs no
     * normalising. Points behind the eye and beyond {@code maxAlong} are ignored.
     */
    public static int nearest(double ox, double oy, double oz, double dx, double dy, double dz,
                              double[][] points, double radius, double maxAlong) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return -1;
        dx /= len;
        dy /= len;
        dz /= len;
        int best = -1;
        double bestT = Double.MAX_VALUE;
        for (int i = 0; i < points.length; i++) {
            double px = points[i][0] - ox, py = points[i][1] - oy, pz = points[i][2] - oz;
            double t = px * dx + py * dy + pz * dz;
            if (t < 0 || t > maxAlong) continue;
            double cx = px - dx * t, cy = py - dy * t, cz = pz - dz * t;
            if (cx * cx + cy * cy + cz * cz > radius * radius) continue;
            if (t < bestT) {
                bestT = t;
                best = i;
            }
        }
        return best;
    }
}
