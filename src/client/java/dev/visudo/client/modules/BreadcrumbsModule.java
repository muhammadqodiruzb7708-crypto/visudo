package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Remembers where you walked and marks it with particles that only you see, to find the way back. */
public final class BreadcrumbsModule extends Module {
    private final IntSetting length = add(new IntSetting("length", "Nechta nuqta eslab qolinadi.", 500, 50, 5000));
    private final Deque<Vec3> trail = new ArrayDeque<>();
    private Level level;
    private int wait;

    public BreadcrumbsModule() {
        super("breadcrumbs", "Yurgan yo'lingizni belgilab boradi.", Category.RENDER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        if (mc.level != level) { // another world or dimension: the old points mean nothing here
            trail.clear();
            level = mc.level;
        }
        Vec3 now = p.position().add(0, 0.2, 0);
        if (trail.isEmpty() || trail.peekLast().distanceToSqr(now) >= 4) trail.addLast(now);
        while (trail.size() > length.get()) trail.removeFirst();
        if (wait-- > 0) return;
        wait = 15;
        for (Vec3 at : trail) {
            double d = at.distanceToSqr(now);
            if (d > 4 && d < 32 * 32) mc.level.addParticle(ParticleTypes.END_ROD, at.x, at.y, at.z, 0, 0, 0);
        }
    }

    @Override
    protected void onDisable() {
        trail.clear();
    }
}
