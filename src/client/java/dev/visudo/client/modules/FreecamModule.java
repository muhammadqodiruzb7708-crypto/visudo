package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

/**
 * A camera that flies free of your body. Your character stands still (the movement, jump, sneak, attack and use keys
 * are held back from the game while this is on) and the keys move the camera instead; the mouse turns both. The camera
 * is a client-side stand-in that is never added to the world, so nothing is sent to the server.
 */
public final class FreecamModule extends Module {
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Kamera tezligi (blok/tik; 20 tik = 1 soniya).", 0.6, 0.1, 3.0));
    private RemotePlayer camera;
    private ClientLevel level;
    private boolean forward, back, left, right, up, down, fast;

    public FreecamModule() {
        super("freecam", "Jismsiz kamera: tanangiz joyida turadi, kamera erkin uchadi.", Category.RENDER);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) throw new IllegalStateException("not in a world");
        level = mc.level;
        camera = new RemotePlayer(level, p.getGameProfile());
        camera.setPos(p.getX(), p.getY(), p.getZ());
        syncLook(p);
        camera.xo = camera.getX();
        camera.yo = camera.getY();
        camera.zo = camera.getZ();
        mc.setCameraEntity(camera);
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getCameraEntity() == camera) mc.setCameraEntity(mc.player);
        camera = null;
        level = null;
        forward = back = left = right = up = down = fast = false;
        if (mc.getWindow() != null) KeyMapping.setAll(); // give the keys back in the state they really are in
    }

    private void syncLook(LocalPlayer p) {
        camera.setYRot(p.getYRot());
        camera.setXRot(p.getXRot());
        camera.yRotO = p.yRotO;
        camera.xRotO = p.xRotO;
    }

    /** Called before every game tick: reads the real keys, then holds them back from the game. */
    public static void beforeTick(Minecraft mc) {
        if (!(Modules.get("freecam") instanceof FreecamModule f) || !f.isEnabled() || mc.player == null) return;
        if (mc.screen != null) {
            f.forward = f.back = f.left = f.right = f.up = f.down = f.fast = false;
            return;
        }
        KeyMapping.setAll(); // re-read the physical state of every key
        var o = mc.options;
        f.forward = o.keyUp.isDown();
        f.back = o.keyDown.isDown();
        f.left = o.keyLeft.isDown();
        f.right = o.keyRight.isDown();
        f.up = o.keyJump.isDown();
        f.down = o.keyShift.isDown();
        f.fast = o.keySprint.isDown();
        o.keyUp.setDown(false);
        o.keyDown.setDown(false);
        o.keyLeft.setDown(false);
        o.keyRight.setDown(false);
        o.keyJump.setDown(false);
        o.keyShift.setDown(false);
        o.keySprint.setDown(false);
        o.keyAttack.setDown(false);
        o.keyUse.setDown(false);
    }

    /** Moves the camera by this many blocks (for commands and tests). */
    public void nudge(double dx, double dy, double dz) {
        if (camera == null) return;
        camera.xo = camera.getX();
        camera.yo = camera.getY();
        camera.zo = camera.getZ();
        camera.setPos(camera.getX() + dx, camera.getY() + dy, camera.getZ() + dz);
    }

    /** The camera's position, or null when the module is off. */
    public double[] position() {
        return camera == null ? null : new double[] {camera.getX(), camera.getY(), camera.getZ()};
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level != level || !p.isAlive()) { // left the world or died: back to normal
            Modules.setEnabled(this, false);
            return;
        }
        Entity cam = camera;
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        camera.xo = camera.getX();
        camera.yo = camera.getY();
        camera.zo = camera.getZ();
        syncLook(p);
        double yaw = Math.toRadians(camera.getYRot()), pitch = Math.toRadians(camera.getXRot());
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch);
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double ahead = (forward ? 1 : 0) - (back ? 1 : 0), side = (right ? 1 : 0) - (left ? 1 : 0), rise = (up ? 1 : 0) - (down ? 1 : 0);
        double mx = fx * ahead + rx * side, my = fy * ahead + rise, mz = fz * ahead + rz * side;
        double len = Math.sqrt(mx * mx + my * my + mz * mz);
        if (len < 1e-6) return;
        double step = speed.get() * (fast ? 2.5 : 1.0) / len;
        camera.setPos(camera.getX() + mx * step, camera.getY() + my * step, camera.getZ() + mz * step);
    }
}
