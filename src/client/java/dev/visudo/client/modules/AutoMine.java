package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Pathfinder.Node;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Autopilotning qazish rejimi: tanlangan blokning eng yaqinini topadi, kerak bo'lsa yo'lni kovlab boradi, qazadi va
 * tushgan narsani oladi. Qazish o'yinchi kabi: nishonga qaraydi va hujum tugmasini bosib turadi.
 */
final class AutoMine {
    private static final int RADIUS = 32, HEIGHT = 24;

    private final AutopilotModule pilot;
    private final Set<BlockPos> skipped = new HashSet<>();
    private String wanted;
    private BlockPos target, last;
    private int since, pickupUntil, mined;
    private boolean dug;

    AutoMine(AutopilotModule pilot) {
        this.pilot = pilot;
    }

    boolean running() {
        return wanted != null;
    }

    /** Shu tickda yo'ldagi to'siq qazildimi (tiqilish tekshiruvi buni hisoblamaydi). */
    boolean dug() {
        return dug;
    }

    void start(String block) {
        stop();
        wanted = block;
    }

    void stop() {
        wanted = null;
        target = last = null;
        skipped.clear();
        since = pickupUntil = mined = 0;
        dug = false;
    }

    void skip() {
        if (target != null) skipped.add(target);
        target = null;
    }

    static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    private boolean matches(BlockState s) {
        String id = id(s);
        return id.equals(wanted) || id.equals("deepslate_" + wanted);
    }

    /** Qazish xavfsizmi: buzilmas emas, sandiq kabi emas, atrofida (ostida ham) suv yoki lava yo'q. */
    private static boolean safe(ClientLevel level, BlockPos p) {
        if (!Breaking.breakable(level, p) || level.getBlockState(p).hasBlockEntity()) return false;
        if (!level.getFluidState(p).isEmpty()) return false;
        for (Direction d : Direction.values()) {
            if (!level.getFluidState(p.relative(d)).isEmpty()) return false;
        }
        return true;
    }

    /** Yo'l ochish uchun kovlasa bo'ladigan blok: asbob bilan qaziladigan yoki barg. */
    static boolean diggable(ClientLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        boolean natural = s.is(BlockTags.MINEABLE_WITH_PICKAXE) || s.is(BlockTags.MINEABLE_WITH_SHOVEL)
            || s.is(BlockTags.MINEABLE_WITH_AXE) || s.is(BlockTags.LEAVES);
        return natural && safe(level, p);
    }

    /** true - autopilot nishon tomon yurishi kerak; false - bu tickda ish shu yerda bajarildi. */
    boolean tick(Minecraft mc, LocalPlayer p) {
        ClientLevel level = mc.level;
        dug = false;
        if (target != null && !matches(level.getBlockState(target))) {
            if (level.getBlockState(target).isAir()) {
                mined++;
                last = target;
                pickupUntil = p.tickCount + 60;
            }
            target = null;
        }
        if (target == null && p.tickCount < pickupUntil && collect(mc, p)) return false;
        if (target == null) {
            target = nearest(level, p);
            since = p.tickCount;
            if (target == null) {
                pilot.mineDone("Yaqinda boshqa " + wanted + " topilmadi. Qazildi: " + mined);
                return false;
            }
            pilot.setGoal(target.getX(), target.getY(), target.getZ());
            Chat.info("Qazishga ketyapman: " + wanted + " " + target.getX() + " " + target.getY() + " " + target.getZ());
        }
        if (p.tickCount - since > 900) { // 45 soniyada yetib bo'lmadi
            skip();
            return false;
        }
        if (Breaking.distSq(p, target) <= Breaking.reach(p) * Breaking.reach(p)) {
            AutopilotModule.release(mc);
            if (!mine(mc, p, target) && p.tickCount - since > 300) skip();
            return false;
        }
        return true;
    }

    /** Yo'lning navbatdagi katagini to'sib turgan blok bo'lsa, qazadi. true - hozir yurmaydi. */
    boolean clear(Minecraft mc, LocalPlayer p, Node n) {
        ClientLevel level = mc.level;
        int feet = Mth.floor(p.getY() + 0.5);
        BlockPos[] cells = {
            n.y() > feet ? new BlockPos(p.getBlockX(), feet + 2, p.getBlockZ()) : null,
            n.y() < feet ? new BlockPos(n.x(), feet + 1, n.z()) : null,
            new BlockPos(n.x(), n.y() + 1, n.z()),
            new BlockPos(n.x(), n.y(), n.z())
        };
        for (BlockPos c : cells) {
            if (c == null || level.getBlockState(c).getCollisionShape(level, c).isEmpty() || !diggable(level, c)) continue;
            if (Breaking.distSq(p, c) > Breaking.reach(p) * Breaking.reach(p)) continue;
            AutopilotModule.release(mc);
            mine(mc, p, c);
            dug = true;
            return true;
        }
        mc.options.keyAttack.setDown(false);
        return false;
    }

    /** Blokka qaraydi va hujum tugmasini bosadi. false - blok ko'rinmayapti yoki asbob yo'q. */
    private boolean mine(Minecraft mc, LocalPlayer p, BlockPos pos) {
        look(p, Vec3.atCenterOf(pos));
        if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            mc.options.keyAttack.setDown(false);
            return false;
        }
        BlockPos seen = hit.getBlockPos();
        // nishonning o'zi ham tekshiriladi: yo'l davomida yoniga suv yoki lava oqib kelgan bo'lishi mumkin
        if (seen.equals(pos) ? !safe(mc.level, seen) : !diggable(mc.level, seen)) {
            mc.options.keyAttack.setDown(false);
            return false;
        }
        BlockState state = mc.level.getBlockState(seen);
        int slot = bestSlot(p, state);
        if (slot >= 0) p.getInventory().setSelectedSlot(slot);
        if (state.requiresCorrectToolForDrops() && !p.getInventory().getItem(p.getInventory().getSelectedSlot()).isCorrectToolForDrops(state)) {
            pilot.mineDone("Hotbarda mos asbob yo'q: " + id(state));
            return false;
        }
        mc.options.keyAttack.setDown(true);
        return true;
    }

    private static int bestSlot(LocalPlayer p, BlockState state) {
        int best = -1;
        float top = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isDamageableItem() && s.getDamageValue() >= s.getMaxDamage() - 2) continue; // sinay degan asbob
            float score = s.getDestroySpeed(state) + (s.isCorrectToolForDrops(state) ? 100 : 0);
            if (score > top) {
                top = score;
                best = i;
            }
        }
        return best;
    }

    private static void look(LocalPlayer p, Vec3 at) {
        Vec3 d = at.subtract(p.getEyePosition());
        p.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        p.setXRot((float) -Math.toDegrees(Math.atan2(d.y, Math.hypot(d.x, d.z))));
    }

    /** Qazilgan joy yonida yotgan narsaning ustiga boradi. */
    private boolean collect(Minecraft mc, LocalPlayer p) {
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ItemEntity) || e.position().distanceTo(Vec3.atCenterOf(last)) > 4 || Math.abs(e.getY() - p.getY()) > 1.2) continue;
            if (e.distanceTo(p) < 0.6) continue;
            AutopilotModule.release(mc);
            look(p, new Vec3(e.getX(), p.getEyeY(), e.getZ()));
            mc.options.keyUp.setDown(true);
            mc.options.keyJump.setDown(p.horizontalCollision && p.onGround());
            return true;
        }
        AutopilotModule.release(mc);
        return p.tickCount < pickupUntil - 45; // narsa paydo bo'lishini biroz kutadi
    }

    private BlockPos nearest(ClientLevel level, LocalPlayer p) {
        BlockPos at = p.blockPosition(), best = null;
        double near = Double.MAX_VALUE;
        int low = Math.max(level.getMinY(), at.getY() - HEIGHT), high = Math.min(level.getMaxY(), at.getY() + HEIGHT);
        for (BlockPos q : BlockPos.betweenClosed(at.getX() - RADIUS, low, at.getZ() - RADIUS, at.getX() + RADIUS, high, at.getZ() + RADIUS)) {
            double d = q.distSqr(at);
            if (d >= near || !matches(level.getBlockState(q)) || skipped.contains(q) || !safe(level, q)) continue;
            near = d;
            best = q.immutable();
        }
        return best;
    }
}
