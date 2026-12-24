package dev.visudo.client.gui;

import dev.visudo.client.modules.CardModule;
import dev.visudo.client.modules.AutoBuilderModule;
import dev.visudo.client.modules.CollapseMapModule;
import dev.visudo.client.modules.CombatAdvisorModule;
import dev.visudo.client.modules.NetJitterModule;
import dev.visudo.client.modules.SurvivalOracleModule;
import dev.visudo.client.modules.CrystalSolverModule;
import dev.visudo.client.modules.ThreatMatrixModule;
import dev.visudo.client.modules.CoordinatesHudModule;
import dev.visudo.client.modules.EspModule;
import dev.visudo.client.modules.NametagsModule;
import dev.visudo.client.modules.KeystrokesModule;
import dev.visudo.client.modules.JitterCompensatorModule;
import dev.visudo.client.modules.LightOverlayModule;
import dev.visudo.client.modules.PhysicsTwinModule;
import dev.visudo.client.modules.PortalRouterModule;
import dev.visudo.client.modules.OreFinderModule;
import dev.visudo.client.modules.PearlEscapeModule;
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
    private static final String[] CARD_NAMES = {"inventory-hud", "shulker-view", "day-counter"};
    private static final HudSurface[] CARDS = {new HudSurface("inventory"), new HudSurface("shulker"), new HudSurface("day")};
    private static final HudSurface TWIN = new HudSurface("twin");
    private static final HudSurface TPS = new HudSurface("tps");
    private static final HudSurface ROUTE = new HudSurface("route");
    private static final HudSurface BUILD = new HudSurface("build");
    private static final HudSurface COLLAPSE = new HudSurface("collapse");
    private static final HudSurface SOLVER = new HudSurface("solver");
    private static final HudSurface THREAT = new HudSurface("threat");
    private static final HudSurface ADVISOR = new HudSurface("advisor");
    private static final HudSurface NET = new HudSurface("net");
    private static final HudSurface SURVIVAL = new HudSurface("survival");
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
        LightOverlayModule light = firstPerson ? on("light-overlay", LightOverlayModule.class) : null;
        PhysicsTwinModule twin = on("physics-twin", PhysicsTwinModule.class);
        JitterCompensatorModule jitter = on("tps-sync", JitterCompensatorModule.class);
        PortalRouterModule router = on("portal-router", PortalRouterModule.class);
        AutoBuilderModule builder = on("auto-builder", AutoBuilderModule.class);
        CollapseMapModule collapse = on("collapse-map", CollapseMapModule.class);
        PearlEscapeModule pearl = on("pearl-escape", PearlEscapeModule.class);
        CrystalSolverModule solver = on("crystal-solver", CrystalSolverModule.class);
        ThreatMatrixModule threat = on("threat-matrix", ThreatMatrixModule.class);
        CombatAdvisorModule advisor = on("combat-advisor", CombatAdvisorModule.class);
        NetJitterModule net = on("net-jitter", NetJitterModule.class);
        SurvivalOracleModule survival = on("survival-oracle", SurvivalOracleModule.class);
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
        if (!anyCard && notices.isEmpty() && coords == null && !showOres && !showBar && !showBadge && stats == null && keys == null && profiler == null && tracers == null && esp == null && tags == null && xray == null && light == null
            && twin == null && jitter == null && router == null
            && builder == null && collapse == null && pearl == null && solver == null && threat == null && advisor == null && net == null && survival == null) return;

        float partial = delta.getGameTimeDeltaPartialTick(false);
        double yaw = p.getViewYRot(partial);
        double px = p.getX(), py = p.getY(), pz = p.getZ();
        String dim = dimension(mc.level);
        int devW = mc.getWindow().getWidth(), devH = mc.getWindow().getHeight();
        double gs = mc.getWindow().getGuiScale();
        double unit = Math.max(0.85, Math.min(3.0, devH / 720.0));
        int margin = Math.max(4, (int) Math.round(6 * unit));
        CanvasGfx measure = new CanvasGfx(new dev.visudo.menu.Canvas(), SmoothText.get(), null, unit);

        int[] stacked = new int[4];

        g.pose().pushMatrix();
        g.pose().scale((float) (1.0 / gs), (float) (1.0 / gs));
        if (twin != null && twin.showLine() && firstPerson) Overlay.path(g, mc, p, partial, devW, devH, unit, twin.path(), twin.length(), twin.landingAt(), twin.damage());
        if (collapse != null && collapse.showMark() && firstPerson && collapse.weakest() != null) Overlay.block(g, mc, p, partial, devW, devH, unit, collapse.weakest(), 0xF0FF4D4D);
        if (pearl != null && pearl.aim() != null && firstPerson) Overlay.path(g, mc, p, partial, devW, devH, unit, pearl.flight().path(), pearl.flight().length(), pearl.flight().length(), pearl.aim().top() ? 0 : 1);
        if (solver != null && solver.showMark() && firstPerson) {
            var planned = solver.plan().steps();
            int[] colors = {0xF06BE08A, 0xF0FFD23F, 0xF0FF4D4D};
            // oxirgi qadam avval chiziladi: bir blok ikki marta ishlatilsa birinchi qadam rangi ustda qoladi
            for (int i = planned.size() - 1; i >= 0; i--) {
                var b = planned.get(i).base();
                Overlay.block(g, mc, p, partial, devW, devH, unit, new net.minecraft.core.BlockPos(b.x(), b.y(), b.z()), colors[i]);
            }
        }
        if (threat != null && firstPerson) {
            if (threat.length() > 0) Overlay.path(g, mc, p, partial, devW, devH, unit, threat.path(), threat.length(), threat.length(), 0);
            if (threat.top() != null) {
                Overlay.block(g, mc, p, partial, devW, devH, unit, threat.top(), 0xF0FF4D4D);
                Overlay.block(g, mc, p, partial, devW, devH, unit, threat.top().above(), 0xF0FF4D4D);
            }
        }
        if (light != null) Overlay.lights(g, mc, p, partial, devW, devH, unit, light.spots());
        if (tracers != null || esp != null || tags != null || xray != null) Overlay.render(g, mc, p, partial, devW, devH, unit, gs, esp, tags, tracers, xray);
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
        if (twin != null && twin.showCard()) card(g, TWIN, measure, unit, devW, devH, margin, stacked, Corners.TOP_LEFT, "Bashorat", twin.rows());
        if (jitter != null && jitter.showCard()) card(g, TPS, measure, unit, devW, devH, margin, stacked, Corners.TOP_RIGHT, "Server", jitter.rows());
        if (router != null && router.showCard()) card(g, ROUTE, measure, unit, devW, devH, margin, stacked, Corners.TOP_LEFT, "Yo'l", router.rows());
        if (builder != null && builder.showCard()) card(g, BUILD, measure, unit, devW, devH, margin, stacked, Corners.TOP_LEFT, "Qurilish", builder.rows(px, py, pz, yaw));
        if (collapse != null && collapse.showCard()) card(g, COLLAPSE, measure, unit, devW, devH, margin, stacked, Corners.TOP_RIGHT, "Qulash", collapse.rows());
        if (solver != null && solver.showCard()) card(g, SOLVER, measure, unit, devW, devH, margin, stacked, Corners.TOP_LEFT, "Zanjir", solver.rows());
        if (advisor != null && advisor.showCard()) card(g, ADVISOR, measure, unit, devW, devH, margin, stacked, Corners.TOP_RIGHT, "Maslahat", advisor.rows());
        if (survival != null && survival.showCard()) card(g, SURVIVAL, measure, unit, devW, devH, margin, stacked, Corners.TOP_LEFT, "Yashash", survival.rows());
        if (net != null && net.showCard()) card(g, NET, measure, unit, devW, devH, margin, stacked, Corners.TOP_LEFT, "Tarmoq", net.rows());
        if (threat != null && threat.showCard()) card(g, THREAT, measure, unit, devW, devH, margin, stacked, Corners.TOP_RIGHT, "Xavf", threat.rows(px, py, pz, yaw));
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

