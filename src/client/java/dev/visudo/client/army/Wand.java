package dev.visudo.client.army;

import dev.visudo.army.Cmd;
import dev.visudo.army.OrderKind;
import dev.visudo.army.Rays;
import dev.visudo.client.modules.ArmyModule;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The wand: hold it (a stick by default) and right-click. Ground: walk there (Shift: walk and fight). An enemy: attack
 * it. One of your units: select or deselect it. The air: select everybody (Shift: select nobody). The click is taken
 * before the game sees it, so the wand never opens a chest or places anything.
 */
public final class Wand {
    private static final double RANGE = 160;

    private Wand() {
    }

    /** Call at the start of every client tick. */
    public static void tick(Minecraft mc) {
        if (!ArmyHub.isRunning() || mc.player == null || mc.level == null || mc.screen != null) return;
        String wand = ArmyModule.wandName();
        if (wand.equals("off")) return;
        ItemStack held = mc.player.getMainHandItem();
        if (held.isEmpty() || !BuiltInRegistries.ITEM.getKey(held.getItem()).getPath().equals(wand)) return;
        while (mc.options.keyUse.consumeClick()) use(mc);
    }

    private static void note(Minecraft mc, String text) {
        mc.player.displayClientMessage(Component.literal(text), true);
    }

    private static void use(Minecraft mc) {
        Snapshots.Snap s = ArmyHub.snap();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 dir = mc.player.getLookAngle();
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(dir.scale(RANGE)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        boolean ground = hit.getType() == HitResult.Type.BLOCK;
        double reach = ground ? hit.getLocation().distanceTo(eye) + 1.5 : RANGE;
        boolean sneak = mc.player.isShiftKeyDown();

        int ei = Rays.nearest(eye.x, eye.y, eye.z, dir.x, dir.y, dir.z, s.enemyPts(), 1.3, reach);
        if (ei >= 0) {
            ArmyHub.send(new Cmd.Give(Cmd.Sel.selected(), OrderKind.ATTACK, false, 0, 0, 0, false, 8, s.enemyIds()[ei], List.of()));
            note(mc, "Hujum: " + s.enemyTypes()[ei]);
            return;
        }
        int ui = Rays.nearest(eye.x, eye.y, eye.z, dir.x, dir.y, dir.z, s.unitPts(), 1.0, reach);
        if (ui >= 0) {
            ArmyHub.send(new Cmd.Select(Cmd.Sel.ids(List.of(s.unitIds()[ui])), "toggle"));
            note(mc, "Birlik tanlandi / bekor qilindi");
            return;
        }
        if (ground) {
            BlockPos p = hit.getBlockPos();
            boolean top = hit.getDirection() == Direction.UP;
            Vec3 at = hit.getLocation();
            double y = top ? p.getY() + 1 : at.y;
            OrderKind k = sneak ? OrderKind.ATTACK_MOVE : OrderKind.MOVE;
            ArmyHub.send(new Cmd.Give(Cmd.Sel.selected(), k, true, at.x, y, at.z, top, 8, null, List.of()));
            note(mc, (sneak ? "Hujum bilan yurish: " : "Yurish: ") + p.getX() + " " + p.getZ());
            return;
        }
        if (sneak) {
            ArmyHub.send(new Cmd.Select(Cmd.Sel.all(), "clear"));
            note(mc, "Tanlov bekor qilindi");
        } else {
            ArmyHub.send(new Cmd.Select(Cmd.Sel.all(), "set"));
            note(mc, "Hammasi tanlandi");
        }
    }
}
