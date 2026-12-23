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

    /** A box on the screen: its outline in pixels and how far in front of the camera it is. */
    public record Rect(double x0, double y0, double x1, double y1, double depth) {
        public double width() {
            return x1 - x0;
        }

        public double height() {
            return y1 - y0;
        }
    }

    /**
     * The outline on the screen of an upright box (an entity's hit box): all eight corners are projected and the
     * smallest rectangle around them is returned. Unlike {@link #project} nothing is slid onto the edge: the result may
     * reach past the screen, and null means the box is behind the camera (or too close to draw sensibly).
     *
     * @param dx     box bottom centre minus camera, east (+x)
     * @param dy     box bottom minus camera, up
     * @param dz     box bottom centre minus camera, south (+z)
     * @param halfW  half of the box width (it is as deep as it is wide)
     * @param height box height
     */
    public static Rect rect(double dx, double dy, double dz, double halfW, double height, double yaw, double pitch, double fov, double w, double h) {
        double ya = Math.toRadians(yaw), pi = Math.toRadians(pitch);
        double fx = -Math.sin(ya) * Math.cos(pi), fy = -Math.sin(pi), fz = Math.cos(ya) * Math.cos(pi);
        double rx = -Math.cos(ya), rz = -Math.sin(ya);
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double tanV = Math.tan(Math.toRadians(Math.max(1, Math.min(170, fov))) / 2), tanH = tanV * (w / h);
        double centre = (dx) * fx + (dy + height / 2) * fy + (dz) * fz;
        if (centre < 0.3) return null;
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            double ex = dx + ((i & 1) == 0 ? -halfW : halfW);
            double ey = dy + ((i & 2) == 0 ? 0 : height);
            double ez = dz + ((i & 4) == 0 ? -halfW : halfW);
            double cx = ex * rx + ez * rz, cy = ex * ux + ey * uy + ez * uz, cz = Math.max(0.05, ex * fx + ey * fy + ez * fz);
            double sx = (0.5 + cx / (cz * tanH) * 0.5) * w, sy = (0.5 - cy / (cz * tanV) * 0.5) * h;
            if (sx < minX) minX = sx;
            if (sx > maxX) maxX = sx;
            if (sy < minY) minY = sy;
            if (sy > maxY) maxY = sy;
        }
        return new Rect(minX, minY, maxX, maxY, centre);
    }

    /**
     * The eight corners of an upright box on the screen, for drawing its edges. The result has 24 numbers: for corner i
     * (bit 0 = east side, bit 1 = top, bit 2 = south side) the screen x, the screen y and the depth in front of the
     * camera; a depth of 0.05 or less means the corner is behind the camera, so an edge that touches it is not drawn.
     * Null when the whole box is behind the camera. Arguments are as in {@link #rect}.
     */
    public static double[] boxCorners(double dx, double dy, double dz, double halfW, double height, double yaw, double pitch, double fov, double w, double h) {
        double ya = Math.toRadians(yaw), pi = Math.toRadians(pitch);
        double fx = -Math.sin(ya) * Math.cos(pi), fy = -Math.sin(pi), fz = Math.cos(ya) * Math.cos(pi);
        double rx = -Math.cos(ya), rz = -Math.sin(ya);
        double ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
        double tanV = Math.tan(Math.toRadians(Math.max(1, Math.min(170, fov))) / 2), tanH = tanV * (w / h);
        if (dx * fx + (dy + height / 2) * fy + dz * fz < -halfW - height) return null;
        double[] out = new double[24];
        boolean any = false;
        for (int i = 0; i < 8; i++) {
            double ex = dx + ((i & 1) == 0 ? -halfW : halfW);
            double ey = dy + ((i & 2) == 0 ? 0 : height);
            double ez = dz + ((i & 4) == 0 ? -halfW : halfW);
            double cx = ex * rx + ez * rz, cy = ex * ux + ey * uy + ez * uz, depth = ex * fx + ey * fy + ez * fz;
            double cz = Math.max(0.05, depth);
            out[i * 3] = (0.5 + cx / (cz * tanH) * 0.5) * w;
            out[i * 3 + 1] = (0.5 - cy / (cz * tanV) * 0.5) * h;
            out[i * 3 + 2] = cz;
            if (depth > 0.05) any = true;
        }
        return any ? out : null;
    }

    private static Point edge(double dirX, double dirY, double w, double h, double mx, double my, boolean behind) {
        if (Math.abs(dirX) < 1e-9 && Math.abs(dirY) < 1e-9) dirY = 1; // straight behind: point down
        double tx = Math.abs(dirX) < 1e-9 ? Double.MAX_VALUE : (w / 2 - mx) / Math.abs(dirX);
        double ty = Math.abs(dirY) < 1e-9 ? Double.MAX_VALUE : (h / 2 - my) / Math.abs(dirY);
        double t = Math.min(tx, ty);
        return new Point(w / 2 + dirX * t, h / 2 + dirY * t, false, behind);
    }
}
