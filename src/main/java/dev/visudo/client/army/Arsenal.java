package dev.visudo.client.army;

import dev.visudo.core.MacePlan;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Which weapon a unit takes for the fight in front of it. A unit that carries a mace hits with it while it is falling
 * onto the enemy (the game's smash bonus); an enemy that holds up a shield gets the axe first (it puts the shield out of
 * use); otherwise the best of sword, spear, axe and mace in the bag is used. Nothing here reaches farther than the game's own
 * reach, and attacks only when the cooldown is back, as a player's would.
 */
public final class Arsenal {
    enum Kind {
        MACE, SWORD, AXE, SPEAR
    }

    /** For the game test: how often the mace was used while falling, and how often an axe was used against a shield. */
    public static volatile int smashes;
    public static volatile int axeOnShield;
    public static volatile int hits;

    private Arsenal() {
    }

    static boolean is(ItemStack s, Kind k) {
        if (s.isEmpty()) return false;
        return switch (k) {
            case MACE -> s.is(Items.MACE);
            case SWORD -> s.is(ItemTags.SWORDS);
            case AXE -> s.is(ItemTags.AXES);
            case SPEAR -> s.is(ItemTags.SPEARS);
        };
    }

    /** Material tier of a tool: wood 1 ... netherite 6. */
    static int tier(ItemStack s) {
        String p = Survivor.path(s.getItem());
        if (p.startsWith("netherite")) return 6;
        if (p.startsWith("diamond")) return 5;
        if (p.startsWith("iron")) return 4;
        if (p.startsWith("copper") || p.startsWith("stone")) return 3;
        if (p.startsWith("golden")) return 2;
        return 1;
    }

    /** The slot of the best item of this kind, or -1. */
    static int find(Bot m, Kind k) {
        Inventory inv = m.getInventory();
        int best = -1, bt = -1;
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (!is(st, k)) continue;
            int t = tier(st);
            if (t > bt) {
                bt = t;
                best = i;
            }
        }
        return best;
    }

    /** Takes the item in hand (moving it into the hotbar when it sits further back). */
    static boolean hold(Bot m, Kind k) {
        int slot = find(m, k);
        if (slot < 0) return false;
        Inventory inv = m.getInventory();
        if (slot > 8) {
            int to = 3;
            ItemStack a = inv.getItem(slot), b = inv.getItem(to);
            inv.setItem(slot, b);
            inv.setItem(to, a);
            slot = to;
        }
        if (inv.getSelectedSlot() != slot) inv.setSelectedSlot(slot);
        return true;
    }

    /** How good an item is in plain melee (higher is better). */
    private static int melee(Kind k, int tier) {
        return switch (k) {
            case SWORD -> 40 + tier * 4;
            case SPEAR -> 30 + tier * 4;
            case AXE -> 24 + tier * 4;
            case MACE -> 18;
        };
    }

    /**
     * Picks the weapon for this tick against a target in reach and attacks when it should.
     *
     * @return true when the unit took part in the fight with a melee weapon (false: nothing to hit with, the caller punches)
     */
    static boolean strike(Bot m, LivingEntity t, double dist, double reach) {
        boolean mace = find(m, Kind.MACE) >= 0, axe = find(m, Kind.AXE) >= 0, spear = find(m, Kind.SPEAR) >= 0;
        double ready = m.getAttackStrengthScale(0.5f);
        boolean blocking = t.isBlocking();
        double fall = m.fallDistance;
        double vy = m.getDeltaMovement().y;
        int sinceAxe = m.axeAt < 0 ? -1 : m.tickCount - m.axeAt;
        MacePlan.Mode mode = axe ? MacePlan.Mode.AXE : MacePlan.Mode.SMASH;
        MacePlan.Decision d = MacePlan.decide(new MacePlan.Input(mode, mace, axe, spear, blocking, dist, reach, fall, vy, ready, sinceAxe, 0, false));
        if (d.hold() != MacePlan.Item.NONE) {
            Kind k = switch (d.hold()) {
                case MACE -> Kind.MACE;
                case AXE -> Kind.AXE;
                default -> Kind.SPEAR;
            };
            if (hold(m, k) && d.attack()) {
                if (k == Kind.MACE && MacePlan.canSmash(fall)) smashes++;
                if (k == Kind.AXE) {
                    m.axeAt = m.tickCount;
                    if (blocking) axeOnShield++;
                }
                hit(m, t);
                return true;
            }
            if (k == Kind.MACE || k == Kind.AXE) return true; // switched; the hit comes on the next tick
        }
        // plain melee with the best thing in the bag
        Kind pick = null;
        int bs = -1;
        for (Kind k : Kind.values()) {
            int slot = find(m, k);
            if (slot < 0) continue;
            int sc = melee(k, tier(m.getInventory().getItem(slot)));
            if (k == Kind.AXE && blocking) sc += 100; // an axe takes a raised shield out of use
            if (sc > bs) {
                bs = sc;
                pick = k;
            }
        }
        if (pick == null) return false;
        hold(m, pick);
        if (ready >= 1.0 && !rise(m)) {
            if (pick == Kind.AXE) {
                m.axeAt = m.tickCount;
                if (blocking) axeOnShield++;
            }
            hit(m, t);
        }
        return true;
    }

    /** Kritik zarba: sakraydi va tushayotganda uradi. true - hali tushishni kutmoqda. */
    private static boolean rise(Bot m) {
        if (m.isInWater() || m.onClimbable()) return false;
        if (m.onGround()) {
            if (m.tickCount - m.leapAt < 14 || m.brink()) return false; // shipi past joyda sakrab bo'lmadi yoki jar yonida: oddiy uradi
            m.leapAt = m.tickCount;
            m.hop = true;
            m.setSprinting(false);
            return true;
        }
        return m.getDeltaMovement().y >= 0 && m.tickCount - m.leapAt < 12;
    }

    private static void hit(Bot m, LivingEntity t) {
        hits++;
        m.attack(t);
        m.swing(InteractionHand.MAIN_HAND);
    }

    /** Takes the sword (or the best melee weapon) in hand while walking to the enemy. */
    static void ready(Bot m) {
        Kind pick = null;
        int bs = -1;
        for (Kind k : Kind.values()) {
            int slot = find(m, k);
            if (slot < 0 || k == Kind.MACE) continue;
            int sc = melee(k, tier(m.getInventory().getItem(slot)));
            if (sc > bs) {
                bs = sc;
                pick = k;
            }
        }
        if (pick != null) hold(m, pick);
    }

    static boolean armed(Bot m) {
        return find(m, Kind.MACE) >= 0 || find(m, Kind.SWORD) >= 0 || find(m, Kind.AXE) >= 0 || find(m, Kind.SPEAR) >= 0;
    }

}
