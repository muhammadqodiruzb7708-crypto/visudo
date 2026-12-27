package dev.visudo.client.modules;

import dev.visudo.core.Bearing;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.Waypoints;
import dev.visudo.menu.CompassBar;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Shows the places saved with /visudo waypoint on the compass bar and can save the spot where you died. The list lives
 * in {@link Waypoints}; the game keeps one file per world.
 */
public final class WaypointsModule extends Module {
    /** Called after the module changed the list, so the game can save it. */
    public static volatile Runnable onListChanged;

    private static final int MAX_MARKERS = 12;
    private final BoolSetting compass = add(new BoolSetting("compass", "Saqlangan joylarni kompas panelida ko'rsatadi.", true));
    private final BoolSetting distance = add(new BoolSetting("distance", "Belgi yonida masofani ham yozadi.", true));
    private final BoolSetting death = add(new BoolSetting("death", "O'lgan joyingizni \"olim\" nomi bilan o'zi saqlaydi.", true));
    private boolean wasDead;

    public WaypointsModule() {
        super("waypoints", "Saqlangan joylarni kompasda ko'rsatadi (joyni autopilot modulidagi tugma saqlaydi).", Category.WORLD);
    }

    public boolean showCompass() {
        return compass.get();
    }

    @Override
    protected void onEnable() {
        wasDead = false;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        boolean dead = p.isDeadOrDying();
        if (dead && !wasDead && death.get()) {
            Waypoints.shared().add("olim", p.getBlockX(), p.getBlockY(), p.getBlockZ(), Dim.of(mc.level));
            Runnable r = onListChanged;
            if (r != null) r.run();
        }
        wasDead = dead;
    }

    /** Adds a compass marker for each saved place in this dimension (the nearest few). */
    public void markers(List<CompassBar.Marker> out, double px, double py, double pz, double yaw, String dim) {
        int n = 0;
        for (Waypoints.Point w : Waypoints.shared().inDimension(dim, px, pz)) {
            if (n++ >= MAX_MARKERS) break;
            double dx = w.x() + 0.5 - px, dz = w.z() + 0.5 - pz;
            double rel = Bearing.relative(Bearing.yawTo(dx, dz), yaw);
            String label = w.name();
            if (distance.get()) label += " " + Math.round(Math.sqrt(dx * dx + dz * dz)) + "m";
            out.add(new CompassBar.Marker(rel, label, 0xFFFFC857));
        }
    }
}
