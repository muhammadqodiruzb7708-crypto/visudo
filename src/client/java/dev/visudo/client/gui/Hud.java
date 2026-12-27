package dev.visudo.client.gui;

import dev.visudo.client.modules.CardModule;
import dev.visudo.client.modules.CoordinatesHudModule;
import dev.visudo.client.modules.EspModule;
import dev.visudo.client.modules.NametagsModule;
import dev.visudo.client.modules.KeystrokesModule;
import dev.visudo.client.modules.OreFinderModule;
import dev.visudo.client.modules.ProfilerModule;
import dev.visudo.client.modules.StatsHudModule;
import dev.visudo.client.modules.TracersModule;
import dev.visudo.client.modules.WaypointsModule;
import dev.visudo.client.modules.XrayModule;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Notices;
import dev.visudo.menu.CanvasGfx;
import dev.visudo.menu.CompassBar;
import dev.visudo.menu.HudCard;
import dev.visudo.menu.HudKeys;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

/** The cards, the notices and the compass bar on the game screen. */
public final class Hud {
    private static final HudSurface COORDS = new HudSurface("coords");
    private static final HudSurface ORES = new HudSurface("ores");
    private static final HudSurface COMPASS = new HudSurface("compass");
    private static final HudSurface BADGE = new HudSurface("badge");
    private static final HudSurface STATS = new HudSurface("stats");
    private static final HudSurface KEYS = new HudSurface("keys");
    private static final HudSurface PROFILE = new HudSurface("profile");
    private static final HudSurface NOTICES = new HudSurface("notices");
    private static final String[] CARD_NAMES = {"inventory-hud", "shulker-view", "day-counter", "build-saver", "blueprint", "bodyguard", "body-swap", "offline-bots", "seed-map"};
    private static final HudSurface[] CARDS = {new HudSurface("inventory"), new HudSurface("shulker"), new HudSurface("day"),
        new HudSurface("saver"), new HudSurface("blueprint"), new HudSurface("guard"), new HudSurface("swap"), new HudSurface("offline"), new HudSurface("seed")};
    private static long fpsWindowStart;
    private static int fpsFrames, fpsValue;
    private static final double BAR_MAX_W = 560, BAR_MARGIN = 10;

    private Hud() {
    }

    private static <T extends Module> T on(String name, Class<T> type) {
        Module m = Modules.get(name);
        return type.isInstance(m) && m.isEnabled() ? type.cast(m) : null;
    }

    private static String dimension(Level level) {
        if (level.dimension() == Level.OVERWORLD) return "overworld";
        if (level.dimension() == Level.NETHER) return "nether";
        if (level.dimension() == Level.END) return "end";
        return "other";
    }

    public static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.options.hideGui) return;
        CoordinatesHudModule coords = on("coordinates", CoordinatesHudModule.class);
        OreFinderModule ores = on("ore-finder", OreFinderModule.class);
        WaypointsModule waypoints = on("waypoints", WaypointsModule.class);
        boolean showOres = ores != null && ores.showCard();
        boolean showBar = (waypoints != null && waypoints.showCompass()) || (ores != null && ores.showCompass());
        boolean showBadge = on("watermark", Module.class) != null;
        StatsHudModule stats = on("stats", StatsHudModule.class);
        KeystrokesModule keys = on("keystrokes", KeystrokesModule.class);
        ProfilerModule profiler = on("profiler", ProfilerModule.class);
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        TracersModule tracers = firstPerson ? on("tracers", TracersModule.class) : null;
        EspModule esp = firstPerson ? on("esp", EspModule.class) : null;
        NametagsModule tags = firstPerson ? on("nametags", NametagsModule.class) : null;
        XrayModule xray = firstPerson ? on("xray", XrayModule.class) : null;
        long nowNs = System.nanoTime();
        fpsFrames++;
        if (nowNs - fpsWindowStart >= 500_000_000L) {
            fpsValue = (int) Math.round(fpsFrames * 1e9 / (nowNs - fpsWindowStart));
            fpsFrames = 0;
            fpsWindowStart = nowNs;
        }
        List<Notices.Line> notices = Notices.visible(30);
        boolean anyCard = false;
        for (String name : CARD_NAMES) anyCard |= on(name, Module.class) != null;
        List<dev.visudo.client.modules.BoxModule.Frame> boxes = WorldBoxes.frames();
        if (!anyCard && boxes.isEmpty() && notices.isEmpty() && coords == null && !showOres && !showBar && !showBadge && stats == null && keys == null && profiler == null && tracers == null && esp == null && tags == null && xray == null) return;

        float partial = delta.getGameTimeDeltaPartialTick(false);
        double yaw = p.getViewYRot(partial);
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        String dim = dimension(mc.level);
        int devW = mc.getWindow().getWidth(), devH = mc.getWindow().getHeight();
        double gs = mc.getWindow().getGuiScale();
        dev.visudo.menu.Design design = dev.visudo.menu.Design.get();
        if (design != null) design.apply(System.currentTimeMillis());
        double unit = Math.max(0.5, Math.max(0.85, Math.min(3.0, devH / 720.0)) * dev.visudo.menu.Theme.look().hudScale());
        int margin = Math.max(4, (int) Math.round(6 * unit));
        CanvasGfx measure = new CanvasGfx(new dev.visudo.menu.Canvas(), SmoothText.get(), null, unit);

        int[] stacked = new int[4];

        g.pose().pushMatrix();
        g.pose().scale((float) (1.0 / gs), (float) (1.0 / gs));
        if (tracers != null || esp != null || tags != null || xray != null) Overlay.render(g, mc, p, partial, devW, devH, unit, gs, esp, tags, tracers, xray);
        if (!boxes.isEmpty()) WorldBoxes.render(g, mc, p, boxes, partial, devW, devH, unit);
        if (showBadge) {
            double[] size = HudCard.measureBadge(measure, "visudo");
            int w = (int) Math.ceil(size[0] * unit) + 1, h = (int) Math.ceil(size[1] * unit) + 1;
            BADGE.show(g, margin, margin, w, h, unit, gfx -> HudCard.drawBadge(gfx, 0, 0, size, "visudo"));
            stacked[0] = h + margin;
        }
        if (coords != null) {
            card(g, COORDS, measure, unit, devW, devH, margin, stacked, coords.corner(), "Joylashuv", coords.rows(px, py, pz, yaw, dim));
        }
        if (showOres) {
            card(g, ORES, measure, unit, devW, devH, margin, stacked, ores.corner(), "Rudalar", ores.rows(px, py, pz, yaw));
        }
        if (stats != null) {
            List<HudCard.Row> rows = stats.rows(fpsValue);
            if (!rows.isEmpty()) card(g, STATS, measure, unit, devW, devH, margin, stacked, stats.corner(), "Ma'lumot", rows);
        }
        if (profiler != null) {
            card(g, PROFILE, measure, unit, devW, devH, margin, stacked, profiler.corner(), "Profiler", profiler.rows());
        }
        for (int i = 0; i < CARD_NAMES.length; i++) {
            if (on(CARD_NAMES[i], Module.class) instanceof CardModule c) {
                List<HudCard.Row> rows = c.rows();
                if (!rows.isEmpty()) card(g, CARDS[i], measure, unit, devW, devH, margin, stacked, c.corner(), c.title(), rows);
            }
        }
        if (keys != null) {
            int w = (int) Math.ceil(HudKeys.WIDTH * unit) + 1, h = (int) Math.ceil(HudKeys.HEIGHT * unit) + 1;
            int ci = Corners.index(keys.corner());
            int[] at = Corners.place(keys.corner(), devW, devH, w, h, margin, stacked[ci]);
            stacked[ci] += h + margin;
            boolean[] down = keys.pressed();
            KEYS.show(g, at[0], at[1], w, h, unit, gfx -> HudKeys.draw(gfx, 0, 0, down));
        }
        if (!notices.isEmpty()) {
            int fit = Math.max(3, (int) (devH / unit * 0.6 / 19));
            List<HudCard.Row> rows = new ArrayList<>();
            for (Notices.Line line : notices.subList(Math.max(0, notices.size() - fit), notices.size())) {
                rows.add(new HudCard.Row("", line.text(), line.error() ? 0xFFFF7A7A : 0));
            }
            card(g, NOTICES, measure, unit, devW, devH, margin, stacked, Corners.TOP_RIGHT, "visudo", rows);
        }
        if (showBar) {
            List<CompassBar.Marker> markers = new ArrayList<>();
            if (waypoints != null && waypoints.showCompass()) waypoints.markers(markers, px, py, pz, yaw, dim);
            if (ores != null && ores.showCompass()) ores.markers(markers, px, py, pz, yaw);
            bar(g, unit, devW, yaw, markers);
        }
        g.pose().popMatrix();
    }

    private static void card(GuiGraphics g, HudSurface surface, CanvasGfx measure, double unit, int devW, int devH, int margin,
                             int[] stacked, String corner, String title, List<HudCard.Row> rows) {
        double[] size = HudCard.measure(measure, title, rows);
        int w = (int) Math.ceil(size[0] * unit) + 1, h = (int) Math.ceil(size[1] * unit) + 1;
        int ci = Corners.index(corner);
        int[] at = Corners.place(corner, devW, devH, w, h, margin, stacked[ci]);
        stacked[ci] += h + margin;
        surface.show(g, at[0], at[1], w, h, unit, gfx -> HudCard.draw(gfx, 0, 0, size, title, rows));
    }

    private static void bar(GuiGraphics g, double unit, int devW, double yaw, List<CompassBar.Marker> markers) {
        double w = Math.min(BAR_MAX_W, devW / unit - 2 * (BAR_MARGIN + 8));
        if (w < 160) return;
        int pw = (int) Math.ceil((w + 2 * BAR_MARGIN) * unit), ph = (int) Math.ceil((CompassBar.HEIGHT + 2 * BAR_MARGIN) * unit);
        int x = (devW - pw) / 2, y = (int) Math.round(2 * unit);
        COMPASS.show(g, x, y, pw, ph, unit, gfx -> CompassBar.draw(gfx, BAR_MARGIN, BAR_MARGIN, w, yaw, markers));
    }
}

