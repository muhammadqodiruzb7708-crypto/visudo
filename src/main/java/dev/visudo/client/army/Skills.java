package dev.visudo.client.army;

import dev.visudo.army.OrderKind;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Botlarning qo'shimcha hunarlari: noldan olmos jihozgacha chiqish, baliq ovi va egasi bilan mashq jangi. */
final class Skills {
    /** Jihozlanish tartibi: har qadam keyingisi uchun kerakli asbobni beradi. */
    private static final List<String> LADDER = List.of("wooden_pickaxe", "stone_pickaxe", "stone_sword", "iron_pickaxe", "iron_sword", "shield",
        "iron_chestplate", "iron_leggings", "iron_helmet", "iron_boots", "diamond_pickaxe", "diamond_sword", "diamond_chestplate", "diamond_leggings",
        "diamond_helmet", "diamond_boots");
    private static final List<String> TIERS = List.of("wooden", "stone", "iron", "diamond", "netherite");

    private static final int CATCH = 3;

    private Skills() {
    }

    // ---- jihozlanish ----

    static void gear(Unit u, Bot m, ServerLevel lv, long now) {
        if (Care.tick(u, m, lv, now)) return;
        if (climb(u, m, lv, now, LADDER)) {
            ArmyHub.say(u.name + " to'liq jihozlandi");
            u.idleHere();
        }
    }

    /**
     * Ro'yxatdagi buyumlarni tartib bilan qo'lga kiritadi. True - hammasi bor. Yo'qolgani (sinsa, halok bo'lsa) qaytadan yasaladi,
     * shuning uchun har safar ro'yxat boshidan qaraladi; topib bo'lmaydigani vaqtincha qoldiriladi.
     */
    static boolean climb(Unit u, Bot m, ServerLevel lv, long now, List<String> want) {
        if (u.trip != null && now % 20 == 0 && u.trip.disarmed(m)) u.trip = null; // cho'kichi sindi: avval yangisini yasaydi
        if (u.trip == null) {
            if (now < u.farmScan) return false;
            String next = raw(u, m, now); // xom go'sht pishirilsa, uch baravar to'yimli
            if (next != null && (u.trip = Quartermaster.fetch(u, m, lv, item("cooked_" + next), m.getInventory().countItem(item(next)))) != null) {
                u.tripFor = next;
                return false;
            }
            if (next != null) u.postponed.put(next, now + 6000);
            next = null;
            for (int i = 0; i < want.size(); i++) {
                String w = want.get(i);
                if (owns(m, w)) continue;
                if (u.postponed.getOrDefault(w, 0L) > now) {
                    if (w.endsWith("_pickaxe")) { // cho'kichsiz keyingisi ham yasalmaydi: boshqa joydan izlaymiz
                        Survivor.explore(u, u.wander, m, lv, now);
                        u.label = "Boshqa joydan izlamoqda";
                        return false;
                    }
                    continue;
                }
                next = w;
                break;
            }
            if (next == null) {
                for (String w : want) if (!owns(m, w)) return false; // qoldirilganlarining vaqti kelishini kutadi
                return true;
            }
            String more = bulk(m, want, next);
            if (more != null && u.postponed.getOrDefault(more, 0L) <= now) next = more;
            int cut = next.indexOf('*');
            Item it = item(cut < 0 ? next : next.substring(0, cut));
            int n = cut < 0 ? 1 : Integer.parseInt(next.substring(cut + 1)) - m.getInventory().countItem(it) - (it == Items.BUCKET ? m.getInventory().countItem(Items.WATER_BUCKET) + m.getInventory().countItem(Items.LAVA_BUCKET) : 0);
            u.trip = Quartermaster.fetch(u, m, lv, it, Math.max(1, n));
            u.tripFor = next;
            if (u.trip == null) {
                u.postponed.put(next, now + 6000);
                return false;
            }
        }
        Quartermaster.Result r = Quartermaster.tick(u, m, lv, u.trip, now);
        if (r == Quartermaster.Result.WORKING) return false;
        String name = u.tripFor;
        u.trip = null;
        u.farmScan = now + 5;
        if (r == Quartermaster.Result.RETRY) return false;
        if (r == Quartermaster.Result.DONE) {
            wear(m, name);
            ArmyHub.say(u.name + ": " + name.replace("*", " x") + " tayyor");
        } else {
            u.postponed.put(name, now + 1200);
        }
        return false;
    }

    /** Pishirishga arziydigan (4 tadan ko'p) xom go'sht; tosh cho'kich bo'lgandan keyin (o'choq uchun tosh kerak). */
    static String raw(Unit u, Bot m, long now) {
        if (!owns(m, "stone_pickaxe")) return null;
        for (String p : new String[] {"beef", "porkchop", "mutton", "chicken", "rabbit"}) if (m.getInventory().countItem(item(p)) >= 4 && u.postponed.getOrDefault(p, 0L) <= now) return p;
        return null;
    }

    private static final java.util.Map<String, Integer> METAL = java.util.Map.of("_pickaxe", 3, "_axe", 3, "_sword", 2, "_shovel", 1, "_helmet", 5, "_chestplate", 8, "_leggings", 7, "_boots", 4);

    /**
     * Bir yurishda ko'proq olib kelish: ro'yxatdagi hamma temir (olmos) buyumga yetadigan xomashyo birdan yig'iladi, yog'och ham
     * zaxirasi bilan olinadi. Hozir bunga hojat bo'lmasa null.
     */
    private static String bulk(Bot m, List<String> want, String next) {
        int logs = 0, planks = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            String p = Survivor.path(s.getItem());
            if (Survivor.isLog(p)) logs += s.getCount();
            else if (Survivor.isPlank(p)) planks += s.getCount();
        }
        if (logs * 4 + planks < 6 && !next.contains("log") && !next.equals("wooden_pickaxe")) return "oak_log*10";
        if (next.equals("shield")) return null; // birinchi temirdan darrov qalqon: usiz g'orga kirilmaydi
        for (String metal : new String[] {"iron", "diamond"}) {
            if (!next.startsWith(metal + "_") && !(metal.equals("iron") && (next.startsWith("bucket") || next.equals("shield") || next.equals("flint_and_steel")))) continue;
            if (!owns(m, metal.equals("iron") ? "stone_pickaxe" : "iron_pickaxe") || next.endsWith("_pickaxe")) continue; // avval cho'kich
            int n = 0;
            for (String w : want) {
                if (owns(m, w)) continue;
                if (w.startsWith(metal + "_")) n += METAL.getOrDefault(w.substring(w.indexOf('_')), 0);
                else if (metal.equals("iron")) n += w.startsWith("bucket") ? 6 : w.equals("shield") || w.equals("flint_and_steel") ? 1 : 0;
            }
            String unit = metal.equals("iron") ? "iron_ingot*" : "diamond*";
            if (n > 0 && !owns(m, unit + n)) return unit + n;
        }
        return null;
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name));
    }

    /** Shu buyum yoki undan yaxshisi bormi (sumkada yoki kiyilgan). */
    static boolean owns(Bot m, String name) {
        int star = name.indexOf('*');
        if (star > 0) {
            String w = name.substring(0, star);
            int n = 0;
            for (int i = 0; i < 36; i++) {
                String p = Survivor.path(m.getInventory().getItem(i).getItem());
                if (p.equals(w) || (w.equals("oak_log") && Survivor.isLog(p)) || w.equals("bucket") && (p.equals("water_bucket") || p.equals("lava_bucket"))) n += m.getInventory().getItem(i).getCount();
            }
            return n >= Integer.parseInt(name.substring(star + 1));
        }
        int cut = name.indexOf('_');
        int tier = cut < 0 ? -1 : TIERS.indexOf(name.substring(0, cut));
        for (int i = 0; i < m.getInventory().getContainerSize(); i++) {
            ItemStack s = m.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            String p = Survivor.path(s.getItem());
            if (p.equals(name)) return true;
            int c = p.indexOf('_');
            if (tier >= 0 && c > 0 && p.substring(c).equals(name.substring(cut)) && TIERS.indexOf(p.substring(0, c)) >= tier) return true;
        }
        return false;
    }

    private static void wear(Bot m, String name) {
        EquipmentSlot slot = name.endsWith("_helmet") ? EquipmentSlot.HEAD : name.endsWith("_chestplate") ? EquipmentSlot.CHEST
            : name.endsWith("_leggings") ? EquipmentSlot.LEGS : name.endsWith("_boots") ? EquipmentSlot.FEET : name.equals("shield") ? EquipmentSlot.OFFHAND : null;
        if (slot == null) return;
        for (int i = 0; i < 36; i++) {
            ItemStack s = m.getInventory().getItem(i);
            if (!Survivor.path(s.getItem()).equals(name)) continue;
            m.getInventory().setItem(i, m.getItemBySlot(slot));
            m.setItemSlot(slot, s);
            return;
        }
    }

    // ---- baliq ovi ----

    static void fish(Unit u, Bot m, ServerLevel lv, long now) {
        u.label = OrderKind.FISH.title;
        int rod = -1;
        for (int i = 0; i < 36; i++) if (m.getInventory().getItem(i).is(Items.FISHING_ROD)) rod = i;
        if (rod < 0) {
            if (m.survival) {
                ArmyHub.say(u.name + ": qarmoq yo'q, unga qarmoq bering");
                u.idleHere();
                return;
            }
            m.getInventory().setItem(7, new ItemStack(Items.FISHING_ROD));
            rod = 7;
        }
        if (m.fishing == null && u.haul >= CATCH && now >= u.farmScan) {
            if (Farmer.deliver(u, m, lv, now)) return;
            u.haul = 0;
        }
        BlockPos water = u.farmCell;
        if (water == null || !lv.getFluidState(water).is(FluidTags.WATER)) {
            if (now < u.farmScan) return;
            u.farmScan = now + 40;
            water = u.farmCell = pond(u, m, lv);
            if (water == null) {
                u.label = "Yaqinda ochiq suv yo'q";
                return;
            }
        }
        double dx = water.getX() + 0.5 - m.getX(), dz = water.getZ() + 0.5 - m.getZ();
        if (Math.hypot(dx, dz) > 7) {
            Pilot.navTo(u, m, lv, water.getX() + 0.5, water.getY() + 1, water.getZ() + 0.5, now);
            return;
        }
        m.getNavigation().stop();
        if (rod > 8) {
            ItemStack a = m.getInventory().getItem(rod);
            m.getInventory().setItem(rod, m.getInventory().getItem(7));
            m.getInventory().setItem(7, a);
            rod = 7;
        }
        m.getInventory().setSelectedSlot(rod);
        boolean bite = m.fishing != null && m.fishing.nibble > 0;
        boolean stale = m.fishing != null && ++u.farmTicks > 900; // qirg'oqqa tushgan yoki ilinib qolgan qarmoq
        if (m.fishing == null) {
            m.faceTo(water.getX() + 0.5, water.getY() + 0.5 + Math.hypot(dx, dz) * 0.35, water.getZ() + 0.5);
            if (now < u.farmScan) return;
        }
        if (m.fishing != null && !bite && !stale) return;
        m.gameMode.useItem(m, lv, m.getMainHandItem(), InteractionHand.MAIN_HAND);
        m.swing(InteractionHand.MAIN_HAND);
        u.farmTicks = 0;
        if (bite) u.haul++;
        u.farmScan = now + 20;
    }

    /** Usti ochiq, atrofi ham suv bo'lgan eng yaqin joy. */
    private static BlockPos pond(Unit u, Bot m, ServerLevel lv) {
        BlockPos c = BlockPos.containing(u.tx, u.ty, u.tz), best = null;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-16, -5, -16), c.offset(16, 3, 16))) {
            if (!lv.hasChunkAt(p) || !lv.getFluidState(p).isSource() || !lv.getBlockState(p.above()).isAir()) continue;
            if (best != null && p.distToCenterSqr(m.position()) >= best.distToCenterSqr(m.position())) continue;
            boolean wide = true;
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) wide &= lv.getFluidState(p.relative(d)).is(FluidTags.WATER);
            if (wide) best = p.immutable();
        }
        return best;
    }

    // ---- mashq jangi ----

    /** Bot egasi bilan jang qiladi va kimdir zaiflashganda to'xtaydi: hech kim halok bo'lmaydi, ikkalasi davolanadi. */
    static void spar(Unit u, Bot m, ServerPlayer owner) {
        u.label = OrderKind.SPAR.title;
        if (owner == null || owner.isDeadOrDying() || m.level() != owner.level()) {
            u.idleHere();
            return;
        }
        boolean mine = owner.getHealth() <= owner.getMaxHealth() * 0.35f, his = m.getHealth() <= m.getMaxHealth() * 0.35f;
        if (mine || his) {
            m.setTarget(null);
            owner.setHealth(owner.getMaxHealth());
            m.setHealth(m.getMaxHealth());
            ArmyHub.say(his ? "Siz yutdingiz! " + u.name + " taslim bo'ldi" : u.name + " yutdi. Yana urinib ko'ring");
            u.idleHere();
            return;
        }
        m.sparWith = owner.getUUID();
        m.sparUntil = m.tickCount + 20;
        m.setTarget(owner);
    }
}
