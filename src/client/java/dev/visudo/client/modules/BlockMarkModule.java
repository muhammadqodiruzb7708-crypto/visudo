package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.Waypoints;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Waypoints mods style block marking: look at a block, sneak and press the pick-block button (middle click) to mark it,
 * again to remove the mark. A mark is an ordinary waypoint: saved per world, listed by /visudo waypoint list and shown
 * on the compass while the waypoints module is on. A beam of particles stands on marked blocks nearby.
 */
public final class BlockMarkModule extends Module {
    private static final String PREFIX = "b-";
    private boolean wasDown;
    private int wait;

    public BlockMarkModule() {
        super("block-mark", "Shift + o'rta tugma bilan qaralayotgan blokni belgilaydi (kompas uchun waypoints ni ham yoqing).", Category.WORLD);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        boolean down = mc.screen == null && p.isShiftKeyDown() && mc.options.keyPickItem.isDown();
        if (down && !wasDown) toggle(mc, p);
        wasDown = down;
        if (wait-- > 0) return;
        wait = 10;
        String dim = Dim.of(mc.level);
        for (Waypoints.Point w : Waypoints.shared().inDimension(dim, p.getX(), p.getZ())) {
            if (!w.name().startsWith(PREFIX)) continue;
            for (int up = 1; up <= 8; up++) {
                mc.level.addParticle(ParticleTypes.END_ROD, w.x() + 0.5, w.y() + up * 0.6 + 0.6, w.z() + 0.5, 0, 0, 0);
            }
        }
    }

    private void toggle(Minecraft mc, LocalPlayer p) {
        HitResult hit = p.pick(128, 1.0f, false);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) return;
        BlockPos at = block.getBlockPos();
        String dim = Dim.of(mc.level);
        String message = null;
        for (Waypoints.Point w : Waypoints.shared().inDimension(dim, p.getX(), p.getZ())) {
            if (w.name().startsWith(PREFIX) && w.x() == at.getX() && w.y() == at.getY() && w.z() == at.getZ()) {
                Waypoints.shared().remove(w.name());
                message = "Belgi o'chirildi: " + w.name();
                break;
            }
        }
        if (message == null) {
            String path = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(at).getBlock()).getPath();
            String base = PREFIX + path.substring(0, Math.min(path.length(), 17));
            int n = 1;
            while (Waypoints.shared().get(base + "-" + n) != null) n++;
            String name = base + "-" + n;
            message = Waypoints.shared().add(name, at.getX(), at.getY(), at.getZ(), dim)
                ? "Belgilandi: " + name + " (" + at.getX() + " " + at.getY() + " " + at.getZ() + ")"
                : "Belgi saqlanmadi (ro'yxat to'lgan bo'lishi mumkin)";
        }
        Runnable changed = WaypointsModule.onListChanged;
        if (changed != null) changed.run();
        p.displayClientMessage(Component.literal(message), true);
    }
}
