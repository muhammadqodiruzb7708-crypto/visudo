package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Targeting;
import dev.visudo.core.Targeting.Cand;
import dev.visudo.core.Weapons;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Hits creatures near you for you. Turns the player towards the chosen creature (you can see it turn), waits for the
 * attack cooldown to recover, and swings with the ordinary attack. The reach is never longer than the game's own
 * reach, and it only hits what it can see. Your own tamed pets and armor stands are left alone.
 */
public final class KillAuraModule extends Module {
    private static final String NEAR = "Yaqin", WEAK = "Zaif", AIM = "Qarshisidagi";
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni uradi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarni uradi.", false));
    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarni uradi.", false));
    private final DoubleSetting range = add(new DoubleSetting("range", "Eng uzoq masofa (blok). O'yinning o'z masofasidan oshmaydi.", 3.0, 1.0, 6.0));
    private final DoubleSetting fov = add(new DoubleSetting("fov", "Ko'rish burchagi (daraja); 360 = hamma tomon.", 360, 30, 360));
    private final ChoiceSetting order = add(new ChoiceSetting("target", "Avval kimni tanlaydi.", NEAR, NEAR, WEAK, AIM));
    private final DoubleSetting cooldown = add(new DoubleSetting("cooldown", "Zarba qachon uriladi (1.0 = to'liq tiklanganda).", 0.95, 0.0, 1.0));
    private final BoolSetting rotate = add(new BoolSetting("rotate", "Nishonga qarab buriladi.", true));
    private final IntSetting turn = add(new IntSetting("turn", "Bir tikda eng ko'pi bilan necha gradus buriladi.", 45, 10, 180));
    private final BoolSetting weapon = add(new BoolSetting("weapon", "Hotbardagi eng yaxshi qilich yoki boltani oladi.", true));
    private final Place.Hand hand = new Place.Hand();
    private int idle, hits;
    private int lastTargetId = -1;

    public KillAuraModule() {
        super("kill-aura", "Yaqin maxluqlarga o'zi qarab, to'g'ri vaqtda uradi.", Category.COMBAT);
        group("Nishon", players, hostile, passive, order, range, fov);
        group("Zarba", cooldown, weapon, rotate, turn);
        showIf(rotate::get, turn);
    }

    /** How many hits were made since the module was switched on. */
    public int hits() {
        return hits;
    }

    @Override
    protected void onEnable() {
        idle = hits = 0;
        lastTargetId = -1;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
    }

    private boolean wanted(LocalPlayer p, Entity e) {
        if (e == p || !(e instanceof LivingEntity le) || !le.isAlive() || le.isRemoved() || e instanceof ArmorStand) return false;
        if (e instanceof TamableAnimal t && t.isTame()) return false;
        if (e instanceof Player) return players.get();
        if (e instanceof Enemy) return hostile.get();
        return passive.get();
    }

    private static double reachDistance(Vec3 eye, AABB box) {
        double dx = Math.max(Math.max(box.minX - eye.x, 0), eye.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - eye.y, 0), eye.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eye.z, 0), eye.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static float yawTo(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz)); // yaw 0 looks along +z
    }

    private static float pitchTo(double dx, double dy, double dz) {
        return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || !p.isAlive() || p.isUsingItem()) return;
        double reach = Math.min(range.get(), p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + 0.8);
        Vec3 eye = p.getEyePosition();
        double yaw = p.getYRot(), pitch = p.getXRot();
        double ly = Math.toRadians(yaw), lp = Math.toRadians(pitch);
        double lx = -Math.sin(ly) * Math.cos(lp), lyy = -Math.sin(lp), lz = Math.cos(ly) * Math.cos(lp);
        List<Cand> cands = new ArrayList<>();
        Map<Integer, LivingEntity> byId = new HashMap<>();
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(reach + 1.5))) {
            if (!wanted(p, e)) continue;
            LivingEntity le = (LivingEntity) e;
            double d = reachDistance(eye, le.getBoundingBox());
            if (d > reach || !p.hasLineOfSight(le)) continue;
            Vec3 c = le.getBoundingBox().getCenter();
            double dx = c.x - eye.x, dy = c.y - eye.y, dz = c.z - eye.z, len = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double cos = len < 1e-6 ? 1 : Mth.clamp((dx * lx + dy * lyy + dz * lz) / len, -1, 1);
            cands.add(new Cand(e.getId(), d, le.getHealth(), Math.toDegrees(Math.acos(cos)), e instanceof Player));
            byId.put(e.getId(), le);
        }
        Targeting.Order o = order.get().equals(WEAK) ? Targeting.Order.HEALTH : order.get().equals(AIM) ? Targeting.Order.ANGLE : Targeting.Order.DISTANCE;
        List<Cand> sorted = Targeting.select(cands, reach, fov.get(), o, players.get());
        if (sorted.isEmpty()) {
            if (++idle > 20) hand.restore(p); // nobody around for a second: the normal hand slot comes back
            lastTargetId = -1;
            return;
        }
        idle = 0;
        LivingEntity target = byId.get(sorted.get(0).id());
        lastTargetId = target.getId();
        if (weapon.get()) {
            List<String> paths = new ArrayList<>();
            for (int i = 0; i < 9; i++) paths.add(Inv.path(p.getInventory().getItem(i)));
            int best = Weapons.best(paths);
            if (best >= 0) hand.select(p, best);
        }
        double off = 0;
        if (rotate.get()) {
            Vec3 c = target.getBoundingBox().getCenter();
            double dx = c.x - eye.x, dy = c.y - eye.y, dz = c.z - eye.z;
            float wantYaw = yawTo(dx, dz), wantPitch = pitchTo(dx, dy, dz);
            float dyaw = Mth.wrapDegrees(wantYaw - p.getYRot()), dpitch = wantPitch - p.getXRot();
            float t = turn.get();
            float sy = Mth.clamp(dyaw, -t, t), sp = Mth.clamp(dpitch, -t, t);
            p.setYRot(p.getYRot() + sy);
            p.setXRot(Mth.clamp(p.getXRot() + sp, -90f, 90f));
            off = Math.hypot(dyaw - sy, dpitch - sp);
        }
        if (off > 12 || !Targeting.ready(p.getAttackStrengthScale(0.5f), cooldown.get())) return;
        mc.gameMode.attack(p, target);
        p.swing(InteractionHand.MAIN_HAND);
        hits++;
    }

    /** The id of the creature chosen in the last tick, or -1 (for tests). */
    public int lastTarget() {
        return lastTargetId;
    }
}
