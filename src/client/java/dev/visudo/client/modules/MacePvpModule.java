package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.MacePlan;
import dev.visudo.core.MacePlan.Decision;
import dev.visudo.core.MacePlan.Mode;
import dev.visudo.core.Module;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Mace fighting for when you drop onto someone. Three ways, picked in the settings:
 * <ul>
 * <li>Oddiy: hit with the mace while you fall onto the target (the longer the fall the harder the smash);</li>
 * <li>Bolta + mace: a target that holds up a shield gets an axe hit first (it puts the shield out of use for a few
 * seconds), then the mace;</li>
 * <li>Nayza + mace: as above, and on the way down the spear is held out (its charge hits what is in front of you), then at
 * the last moment, within reach, the mace takes over for the smash.</li>
 * </ul>
 * It does what a player's hands do: selects a hotbar slot, holds the use key, swings. The reach is never longer than the
 * game's own, and it only hits what it can see. It does not lift you into the air; you drop from a height yourself
 * (a ledge, a wind charge, an elytra). For single-player and your own server.
 */
public final class MacePvpModule extends Module {
    private final ChoiceSetting mode = add(new ChoiceSetting("mode", "Rejim: oddiy mace zarbasi, bolta + mace (qalqonga qarshi) yoki nayza + mace.",
        Mode.SMASH.title, Mode.SMASH.title, Mode.AXE.title, Mode.SPEAR.title));
    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarga uradi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarga uradi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarga uradi.", false));
    private final DoubleSetting range = add(new DoubleSetting("range", "Zarba masofasi (blok). O'yinning o'z masofasidan oshmaydi.", 3.0, 1.0, 3.0));
    private final DoubleSetting dive = add(new DoubleSetting("dive-range", "Nayza rejimida tushish qancha masofadan boshlanadi (blok).", 9.0, 4.0, 16.0));
    private final BoolSetting ground = add(new BoolSetting("ground-hits", "Yerda turganda ham mace bilan uradi (tiklangandan keyin).", false));
    private final BoolSetting rotate = add(new BoolSetting("rotate", "Nishonga qarab buriladi.", true));
    private final IntSetting turn = add(new IntSetting("turn", "Bir tikda eng ko'pi bilan necha gradus buriladi.", 90, 10, 180));
    private final Place.Hand hand = new Place.Hand();
    private int idle, hits, sinceAxe = -1, smashes;
    private boolean charging;
    private String note = "";

    public MacePvpModule() {
        super("mace-pvp", "Mace bilan tepadan tushib urish: oddiy, bolta + mace (qalqonga qarshi) va nayza + mace rejimlari.", Category.COMBAT);
        group("Nishon", players, hostile, passive, range);
        group("Zarba", dive, ground, rotate, turn);
        showIf(() -> mode.get().equals(Mode.SPEAR.title), dive);
        showIf(rotate::get, turn);
    }

    /** How many hits were made since the module was switched on. */
    public int hits() {
        return hits;
    }

    /** How many of them were smash hits (made while falling enough). */
    public int smashes() {
        return smashes;
    }

    /** What the module is doing right now (for the screen and for tests). */
    public String note() {
        return note;
    }

    @Override
    protected void onEnable() {
        idle = hits = smashes = 0;
        sinceAxe = -1;
        charging = false;
        note = "";
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        stopCharge(mc);
        hand.restore(mc.player);
    }

    private void stopCharge(Minecraft mc) {
        if (charging) {
            mc.options.keyUse.setDown(false);
            charging = false;
        }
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
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static float pitchTo(double dx, double dy, double dz) {
        return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    private static boolean isMace(String path) {
        return path.equals("mace");
    }

    private static boolean isAxe(String path) {
        return path.endsWith("_axe");
    }

    private static boolean isSpear(String path) {
        return path.endsWith("_spear");
    }

    /** The hotbar slot of the best item of a kind (1 = mace, 2 = axe, 3 = spear), or -1. Better materials win. */
    private static int slotOf(LocalPlayer p, int kind) {
        int best = -1, bestTier = -1;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            String path = Inv.path(s);
            boolean ok = kind == 1 ? isMace(path) : kind == 2 ? isAxe(path) : isSpear(path);
            if (!ok) continue;
            int tier = path.startsWith("netherite_") ? 5 : path.startsWith("diamond_") ? 4 : path.startsWith("iron_") ? 3
                : path.startsWith("stone_") || path.startsWith("copper_") ? 2 : 1;
            if (tier > bestTier) {
                bestTier = tier;
                best = i;
            }
        }
        return best;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null || !p.isAlive()) {
            stopCharge(mc);
            return;
        }
        if (sinceAxe >= 0 && sinceAxe < 10_000) sinceAxe++;
        Mode m = Mode.ofTitle(mode.get());
        double reach = Math.min(range.get(), p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE));
        double search = (m == Mode.SPEAR ? dive.get() : reach) + 1.0;
        Vec3 eye = p.getEyePosition();
        LivingEntity target = null;
        double best = Double.MAX_VALUE;
        for (Entity e : mc.level.getEntities(p, p.getBoundingBox().inflate(search + 2.0))) {
            if (!wanted(p, e)) continue;
            LivingEntity le = (LivingEntity) e;
            double d = reachDistance(eye, le.getBoundingBox());
            if (d > search) continue;
            if (d <= reach && !p.hasLineOfSight(le)) continue;
            if (d < best) {
                best = d;
                target = le;
            }
        }
        if (target == null) {
            stopCharge(mc);
            note = "nishon yo'q";
            if (++idle > 20) hand.restore(p);
            return;
        }
        idle = 0;

        int maceSlot = slotOf(p, 1), axeSlot = slotOf(p, 2), spearSlot = slotOf(p, 3);
        Decision d = MacePlan.decide(new MacePlan.Input(m, maceSlot >= 0, axeSlot >= 0, spearSlot >= 0, target.isBlocking(), best, reach,
            p.fallDistance, p.getDeltaMovement().y, p.getAttackStrengthScale(0.5f), sinceAxe, dive.get(), ground.get()));
        note = d.note();

        int slot = switch (d.hold()) {
            case MACE -> maceSlot;
            case AXE -> axeSlot;
            case SPEAR -> spearSlot;
            default -> -1;
        };
        if (slot >= 0) hand.select(p, slot);

        double off = 0;
        boolean airborne = !p.onGround();
        if (rotate.get() && slot >= 0 && (best <= reach || airborne)) {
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

        if (d.charge()) {
            mc.options.keyUse.setDown(true);
            charging = true;
        } else {
            stopCharge(mc);
        }
        if (d.attack() && off <= 12 && slot >= 0) {
            boolean smash = d.hold() == MacePlan.Item.MACE && MacePlan.canSmash(p.fallDistance);
            mc.gameMode.attack(p, target);
            p.swing(InteractionHand.MAIN_HAND);
            hits++;
            if (smash) smashes++;
            if (d.hold() == MacePlan.Item.AXE) sinceAxe = 0;
        }
    }
}
