package dev.visudo.core;

/**
 * Turns "where is it, seen from the camera" into a point on the screen (a pinhole camera with a vertical field of
 * view, the way the game draws). Points that are off the screen or behind you are slid along the line from the
 * screen centre to the nearest screen edge, so a pointer can still show the direction. Contains no game classes.
 */
public final class Projection {
    /** {@code x}, {@code y} in screen pixels (y grows downward). {@code onScreen}: inside the margin. {@code behind}: behind the camera. */
    public record Point(double x, double y, boolean onScreen, boolean behind) {
    }

    private Projection() {
    }

    /**
     * @param dx    target minus camera, east (+x)
     * @param dy    target minus camera, up
     * @param dz    target minus camera, south (+z)
     * @param yaw   degrees as the game stores them: 0 looks south (+z), 90 looks west (-x)
     * @param pitch degrees as the game stores them: positive looks down
     * @param fov   vertical field of view in degrees
     * @param w     screen width in pixels
     * @param h     screen height in pixels
     * @param margin pixels kept free around the edge for points that are slid onto it
     */
    public static Point project(double dx, double dy, double dz, double yaw, double pitch, double fov, double w, double h, double margin) {
        double ya = Math.toRadians(yaw), pi = Math.toRadians(pitch);
        double fx = -Math.sin(ya) * Math.cos(pi), fy = -Math.sin(pi), fz = Math.cos(ya) * Math.cos(pi); // forward
        double rx = -Math.cos(ya), rz = -Math.sin(ya);                                                 // right
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;                                    // up = right x forward
        double cx = dx * rx + dz * rz, cy = dx * ux + dy * uy + dz * uz, cz = dx * fx + dy * fy + dz * fz;
        double tanV = Math.tan(Math.toRadians(Math.max(1, Math.min(170, fov))) / 2), tanH = tanV * (w / h);
        double mx = Math.min(margin, w / 2 - 1), my = Math.min(margin, h / 2 - 1);
        if (cz > 1e-4) {
            double sx = (0.5 + cx / (cz * tanH) * 0.5) * w, sy = (0.5 - cy / (cz * tanV) * 0.5) * h;
            if (sx >= mx && sx <= w - mx && sy >= my && sy <= h - my) return new Point(sx, sy, true, false);
            return edge(sx - w / 2, sy - h / 2, w, h, mx, my, false);
        }
        // behind the camera: the way to turn is where the target sits to the side of and above the view axis
        return edge(cx, -cy, w, h, mx, my, true);
    }

    private static Point edge(double dirX, double dirY, double w, double h, double mx, double my, boolean behind) {
        if (Math.abs(dirX) < 1e-9 && Math.abs(dirY) < 1e-9) dirY = 1; // straight behind: point down
        double tx = Math.abs(dirX) < 1e-9 ? Double.MAX_VALUE : (w / 2 - mx) / Math.abs(dirX);
        double ty = Math.abs(dirY) < 1e-9 ? Double.MAX_VALUE : (h / 2 - my) / Math.abs(dirY);
        double t = Math.min(tx, ty);
        return new Point(w / 2 + dirX * t, h / 2 + dirY * t, false, behind);
    }
}
