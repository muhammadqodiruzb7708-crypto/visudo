package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Blast;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.CrystalPlan;
import dev.visudo.core.CrystalPlan.Option;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * End crystal fighting, tuned for crystal PvP. Every tick it picks the nearest creature as the target, then
 * (1) breaks the crystal near you that hurts the target most, and (2) places a new crystal on obsidian or bedrock
 * where it will. The damage is worked out the way the game does it: distance, how much of the body the blast can see
 * (blocks in the way count), difficulty, armor, toughness and protection enchantments. A crystal is skipped when it
 * would hurt you more than {@code max-self} or could leave you at a heart. A crystal that kills the target is always
 * taken; with {@code face-place} a weak hit is enough once the target is low. It uses the normal reach of the game and
 * the same clicks you would make. It does not turn the player. For your own world or your own server.
 */
public final class CrystalAuraModule extends Module {
    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarni nishon qiladi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni nishon qiladi.", true));
    private final BoolSetting passive = add(new BoolSetting("passive", "Tinch hayvonlarni nishon qiladi.", false));
    private final DoubleSetting targetRange = add(new DoubleSetting("target-range", "Nishon qanchalik uzoqda bo'lishi mumkin (blok).", 10.0, 3.0, 12.0));
    private final DoubleSetting placeRange = add(new DoubleSetting("place-range", "Kristal qo'yish masofasi (blok). O'yinning o'z masofasidan oshmaydi.", 4.5, 2.0, 6.0));
    private final DoubleSetting breakRange = add(new DoubleSetting("break-range", "Kristalni urish masofasi (blok). O'yinning o'z masofasidan oshmaydi.", 3.8, 2.0, 6.0));
    private final DoubleSetting minDamage = add(new DoubleSetting("min-damage", "Nishonga kamida shuncha zarar bermasa, kristal qo'ymaydi.", 5.0, 0.5, 20.0));
    private final DoubleSetting maxSelf = add(new DoubleSetting("max-self", "O'zingizga shundan ko'p zarar bersa, kristal ishlatmaydi.", 6.0, 0.0, 20.0));
    private final DoubleSetting facePlace = add(new DoubleSetting("face-place", "Nishon salomatligi shundan kam bo'lsa, kuchsiz zarba ham yetadi (0 = o'chiq).", 6.0, 0.0, 20.0));
    private final IntSetting placeDelay = add(new IntSetting("place-delay", "Kristal qo'yishlar orasidagi tik.", 2, 0, 10));
    private final IntSetting breakDelay = add(new IntSetting("break-delay", "Kristal urishlar orasidagi tik.", 1, 0, 10));
    private final BoolSetting switchHand = add(new BoolSetting("switch", "Kristal hotbarda bo'lsa, qo'liga oladi (offhand'dagi kristal avval ishlatiladi).", true));
    private final Place.Hand hand = new Place.Hand();
    private int placeCd, breakCd, idle, places, breaks;
    private boolean warned;

    public CrystalAuraModule() {
        super("crystal-aura", "End kristalni zarar hisobi bilan qo'yadi va portlatadi (crystal PvP).", Category.COMBAT);
        group("Nishon", players, hostile, passive, targetRange);
        group("Zarar", minDamage, maxSelf, facePlace);
        group("Tezlik va masofa", placeRange, breakRange, placeDelay, breakDelay, switchHand);
    }

    public int places() {
        return places;
    }

    public int breaks() {
        return breaks;
    }

    @Override
    protected void onEnable() {
        placeCd = breakCd = idle = places = breaks = 0;
        warned = false;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
    }

    // ---- the damage the game would do ------------------------------------------------------------------------

    /** Share of the body of {@code e} that a blast at {@code center} can see: the game's own sampling grid and ray test. */
    private static double seen(ClientLevel level, Vec3 center, Entity e) {
        AABB box = e.getBoundingBox();
        double sx = 1.0 / ((box.maxX - box.minX) * 2.0 + 1.0), sy = 1.0 / ((box.maxY - box.minY) * 2.0 + 1.0), sz = 1.0 / ((box.maxZ - box.minZ) * 2.0 + 1.0);
        double ox = (1.0 - Math.floor(1.0 / sx) * sx) / 2.0, oz = (1.0 - Math.floor(1.0 / sz) * sz) / 2.0;
        if (sx < 0 || sy < 0 || sz < 0) return 0;
        int clear = 0, total = 0;
        for (double fx = 0; fx <= 1.0; fx += sx) {
            for (double fy = 0; fy <= 1.0; fy += sy) {
                for (double fz = 0; fz <= 1.0; fz += sz) {
                    Vec3 from = new Vec3(Mth.lerp(fx, box.minX, box.maxX) + ox, Mth.lerp(fy, box.minY, box.maxY), Mth.lerp(fz, box.minZ, box.maxZ) + oz);
                    if (level.clip(new ClipContext(from, center, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS) clear++;
                    total++;
                }
            }
        }
        return Blast.exposure(clear, total);
    }

    /** Total protection factor of the four armor pieces (protection counts 1 per level, blast protection 2), at most 20. */
    private static double epf(ClientLevel level, LivingEntity e) {
        try {
            var lookup = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            Holder<Enchantment> prot = lookup.getOrThrow(Enchantments.PROTECTION);
            Holder<Enchantment> blast = lookup.getOrThrow(Enchantments.BLAST_PROTECTION);
            int total = 0;
            for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
                ItemStack st = e.getItemBySlot(s);
                total += EnchantmentHelper.getItemEnchantmentLevel(prot, st) + 2 * EnchantmentHelper.getItemEnchantmentLevel(blast, st);
            }
            return Math.min(total, 20);
        } catch (RuntimeException ex) {
            return 0; // unknown: count no protection (this makes our own damage look bigger, which is the safe side)
        }
    }

    private static double damage(ClientLevel level, LivingEntity e, Vec3 center, double exposure) {
        double dist = Math.sqrt(e.distanceToSqr(center));
        return Blast.toTarget(dist, exposure, e.getArmorValue(), e.getAttributeValue(Attributes.ARMOR_TOUGHNESS), epf(level, e),
            level.getDifficulty().getId(), e instanceof Player);
    }

    private static double reachDistance(Vec3 eye, AABB box) {
        double dx = Math.max(Math.max(box.minX - eye.x, 0), eye.x - box.maxX);
        double dy = Math.max(Math.max(box.minY - eye.y, 0), eye.y - box.maxY);
        double dz = Math.max(Math.max(box.minZ - eye.z, 0), eye.z - box.maxZ);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    // ---- choosing what to do ----------------------------------------------------------------------------------

    private boolean wanted(LocalPlayer p, Entity e) {
        if (e == p || !(e instanceof LivingEntity le) || !le.isAlive() || le.isRemoved() || e instanceof ArmorStand) return false;
        if (e instanceof TamableAnimal t && t.isTame()) return false;
        if (e instanceof Player) return players.get();
        if (e instanceof Enemy) return hostile.get();
        return passive.get();
    }

    private List<LivingEntity> targets(LocalPlayer p, ClientLevel level) {
        Vec3 eye = p.getEyePosition();
        double r = targetRange.get();
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : level.getEntities(p, p.getBoundingBox().inflate(r))) {
            if (wanted(p, e) && reachDistance(eye, e.getBoundingBox()) <= r) out.add((LivingEntity) e);
        }
        out.sort(Comparator.comparingDouble(e -> reachDistance(eye, e.getBoundingBox())));
        return out.size() > 3 ? new ArrayList<>(out.subList(0, 3)) : out;
    }

    /** What a blast at {@code center} does to the best target (largest damage) and to us. */
    private Option evaluate(ClientLevel level, LocalPlayer p, List<LivingEntity> targets, Vec3 center, int id) {
        double best = 0;
        for (LivingEntity t : targets) best = Math.max(best, damage(level, t, center, seen(level, center, t)));
        double self = damage(level, p, center, seen(level, center, p));
        return new Option(id, best, self);
    }

    /** Whether a crystal could be put on top of this block right now (the game's own rules). */
    private static boolean crystalSpot(ClientLevel level, LocalPlayer p, BlockPos base) {
        BlockState b = level.getBlockState(base);
        if (!b.is(Blocks.OBSIDIAN) && !b.is(Blocks.BEDROCK)) return false;
        BlockPos up = base.above();
        if (!level.isEmptyBlock(up)) return false;
        AABB box = new AABB(up.getX(), up.getY(), up.getZ(), up.getX() + 1, up.getY() + 2, up.getZ() + 1);
        if (p.getBoundingBox().intersects(box)) return false;
        return level.getEntities(p, box).isEmpty();
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null || mc.screen != null || !p.isAlive()) return;
        if (placeCd > 0) placeCd--;
        if (breakCd > 0) breakCd--;
        List<LivingEntity> targets = targets(p, level);
        if (targets.isEmpty()) {
            if (++idle > 20) hand.restore(p); // nobody around for a second: the normal hand slot comes back
            return;
        }
        idle = 0;
        double myHealth = p.getHealth() + p.getAbsorptionAmount();
        LivingEntity first = targets.get(0);
        double targetHealth = first.getHealth() + first.getAbsorptionAmount();
        double min = CrystalPlan.minDamage(minDamage.get(), facePlace.get(), targetHealth);
        if (breakCd == 0) breakOne(mc, p, level, targets, min, myHealth, targetHealth);
        if (placeCd == 0) placeOne(mc, p, level, targets, min, myHealth, targetHealth);
    }

    private void breakOne(Minecraft mc, LocalPlayer p, ClientLevel level, List<LivingEntity> targets, double min, double myHealth, double targetHealth) {
        double reach = Math.min(breakRange.get(), p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + 0.8);
        Vec3 eye = p.getEyePosition();
        List<Option> options = new ArrayList<>();
        Map<Integer, EndCrystal> byId = new HashMap<>();
        for (EndCrystal c : level.getEntitiesOfClass(EndCrystal.class, p.getBoundingBox().inflate(reach + 2))) {
            if (!c.isAlive() || reachDistance(eye, c.getBoundingBox()) > reach) continue;
            options.add(evaluate(level, p, targets, c.position(), c.getId()));
            byId.put(c.getId(), c);
        }
        int pick = CrystalPlan.best(options, min, maxSelf.get(), myHealth, targetHealth);
        if (pick < 0) return;
        EndCrystal crystal = byId.get(options.get(pick).id());
        mc.gameMode.attack(p, crystal);
        p.swing(InteractionHand.MAIN_HAND);
        breaks++;
        breakCd = breakDelay.get();
    }

    private void placeOne(Minecraft mc, LocalPlayer p, ClientLevel level, List<LivingEntity> targets, double min, double myHealth, double targetHealth) {
        InteractionHand useHand = InteractionHand.MAIN_HAND;
        int slot = -1;
        if (p.getOffhandItem().is(Items.END_CRYSTAL)) {
            useHand = InteractionHand.OFF_HAND;
        } else {
            for (int i = 0; i < 9; i++) {
                if (p.getInventory().getItem(i).is(Items.END_CRYSTAL)) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0 || !switchHand.get() && p.getInventory().getSelectedSlot() != slot) {
                if (!warned) {
                    warned = true;
                    Chat.info("Hotbarda end kristal yo'q.");
                }
                return;
            }
        }
        double reach = Math.min(placeRange.get(), Breaking.reach(p) + 0.4);
        Vec3 eye = p.getEyePosition();
        int r = (int) Math.ceil(reach);
        BlockPos at = p.blockPosition();
        // cheap first pass: the most a blast at this spot could do to a target (full exposure) must reach the minimum
        List<Object[]> spots = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos base = at.offset(dx, dy, dz);
                    Vec3 top = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
                    if (top.distanceTo(eye) > reach || !crystalSpot(level, p, base)) continue;
                    double bound = 0;
                    for (LivingEntity t : targets) bound = Math.max(bound, damage(level, t, top, 1.0));
                    if (bound >= Math.min(min, targetHealth)) spots.add(new Object[] {base, top, bound});
                }
            }
        }
        if (spots.isEmpty()) return;
        spots.sort((a, b) -> Double.compare((double) b[2], (double) a[2]));
        List<Option> options = new ArrayList<>();
        int n = Math.min(spots.size(), 6);
        for (int i = 0; i < n; i++) options.add(evaluate(level, p, targets, (Vec3) spots.get(i)[1], i));
        int pick = CrystalPlan.best(options, min, maxSelf.get(), myHealth, targetHealth);
        if (pick < 0) return;
        BlockPos base = (BlockPos) spots.get(pick)[0];
        if (slot >= 0) hand.select(p, slot);
        Vec3 click = new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
        InteractionResult res = mc.gameMode.useItemOn(p, useHand, new BlockHitResult(click, Direction.UP, base, false));
        if (res instanceof InteractionResult.Success) {
            p.swing(useHand);
            places++;
            placeCd = placeDelay.get();
        }
    }
}
