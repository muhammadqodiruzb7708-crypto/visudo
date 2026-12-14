package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Projection;
import dev.visudo.menu.CanvasGfx;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a thin line on the screen from the bottom (or the middle) to every creature near you. A creature that is off
 * the screen or behind you gets a dot at the edge, in its direction. It is a picture laid over the game: the world is
 * not changed and nothing is sent. It reads your view direction and the field of view setting, so it is exact in first
 * person and a little off while you sprint (the game widens the view then).
 */
public final class TracersModule extends Module {
    private static final String BOTTOM = "Pastdan", CENTER = "Markazdan";
    private final BoolSetting players = add(new BoolSetting("players", "O'yinchilarga chiziq tortadi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarga chiziq tortadi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarga chiziq tortadi.", false));
    private final BoolSetting items = add(new BoolSetting("items", "Yerdagi buyumlarga chiziq tortadi.", false));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok).", 48, 8, 96));
    private final IntSetting count = add(new IntSetting("count", "Eng yaqin nechta nishonga chiziq tortiladi.", 8, 1, 16));
    private final DoubleSetting width = add(new DoubleSetting("width", "Chiziq qalinligi.", 1.5, 0.5, 4.0));
    private final ChoiceSetting from = add(new ChoiceSetting("from", "Chiziq ekranning qayerdan boshlanadi.", BOTTOM, BOTTOM, CENTER));
    private int shown;

    /** A creature as the HUD needs it: a point in device pixels, whether it is really on the screen, its colour. */
    public record Target(double x, double y, boolean onScreen, int color, double distance) {
    }

    public TracersModule() {
        super("tracers", "Atrofdagi maxluqlarga ekranda chiziq tortadi (dunyoga tegmaydi).", Category.RENDER);
    }

    /** How many lines were drawn in the last frame. */
    public int shown() {
        return shown;
    }

    private int colorOf(Entity e) {
        if (e instanceof Player) return players.get() ? 0xFF8F86FF : 0;
        if (e instanceof ItemEntity) return items.get() ? 0xFFFFD84A : 0;
        if (e instanceof Enemy) return hostile.get() ? 0xFFFF6B6B : 0;
        if (e instanceof LivingEntity) return passive.get() ? 0xFF7BD88F : 0;
        return 0;
    }

    /** The nearest creatures of the wanted kinds, projected on a screen of devW x devH pixels. */
    public List<Target> targets(LocalPlayer p, ClientLevel level, float partial, int devW, int devH, double fov) {
        List<Target> out = new ArrayList<>();
        shown = 0;
        double r = range.get();
        Entity cam = Minecraft.getInstance().getCameraEntity(); // the free camera, when freecam is on
        if (cam == null) cam = p;
        Vec3 eye = cam.getEyePosition(partial);
        double yaw = cam.getViewYRot(partial), pitch = cam.getViewXRot(partial);
        double margin = Math.max(14, devH / 40.0);
        for (Entity e : level.getEntities(p, new AABB(p.getX() - r, p.getY() - r, p.getZ() - r, p.getX() + r, p.getY() + r, p.getZ() + r))) {
            int color = colorOf(e);
            if (color == 0 || e.isInvisibleTo(p) && !(e instanceof Player)) continue;
            double d = e.distanceTo(p);
            if (d > r) continue;
            double ex = e.xo + (e.getX() - e.xo) * partial, ey = e.yo + (e.getY() - e.yo) * partial, ez = e.zo + (e.getZ() - e.zo) * partial;
            ey += e.getBbHeight() / 2;
            Projection.Point pt = Projection.project(ex - eye.x, ey - eye.y, ez - eye.z, yaw, pitch, fov, devW, devH, margin);
            out.add(new Target(pt.x(), pt.y(), pt.onScreen(), color, d));
        }
        out.sort(Comparator.comparingDouble(Target::distance));
        if (out.size() > count.get()) out = new ArrayList<>(out.subList(0, count.get()));
        shown = out.size();
        return out;
    }

    /** Draws the lines and dots. Coordinates are device pixels; {@code unit} is device pixels per design unit. */
    public void paint(CanvasGfx gfx, List<Target> targets, int devW, int devH, double unit) {
        boolean bottom = BOTTOM.equals(from.get());
        double ax = devW / 2.0 / unit, ay = (bottom ? devH - Math.max(6, devH / 90.0) : devH / 2.0) / unit;
        double t = width.get();
        for (Target tg : targets) {
            double tx = tg.x() / unit, ty = tg.y() / unit;
            double dx = tx - ax, dy = ty - ay, len = Math.sqrt(dx * dx + dy * dy);
            double sx = ax, sy = ay;
            if (!bottom && len > 1e-6) { // keep the middle of the screen clear around the crosshair
                double gap = Math.min(len, 14);
                sx += dx / len * gap;
                sy += dy / len * gap;
            }
            int strong = tg.color(), line = (strong & 0x00FFFFFF) | (tg.onScreen() ? 0xEE000000 : 0xAA000000);
            if (len > 1e-6) {
                gfx.line(sx, sy, tx, ty, t + 2.2, 0x66000000); // a dark edge keeps the line readable on any background
                gfx.line(sx, sy, tx, ty, t, line);
            }
            double rad = tg.onScreen() ? 4.5 : 3.5;
            gfx.round(tx - rad - 1, ty - rad - 1, rad * 2 + 2, rad * 2 + 2, rad + 1, 0x88000000);
            gfx.round(tx - rad, ty - rad, rad * 2, rad * 2, rad, strong);
        }
    }
}
