package dev.visudo.client.army;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Tanadan tanaga o'tish: egasi botning o'rniga, bot egasining o'rniga o'tadi; joy, inventar, jon, ochlik, effektlar va
 * tajriba almashadi. Shuning uchun bot tanasida o'yinning hamma narsasi odatdagidek ishlaydi. Egasining haqiqiy narsalari
 * o'rinbosar botda turadi, u shu paytda zarar ko'rmaydi va hech qayerga ketmaydi.
 */
final class BodySwap {
    /** Egasining tanasini saqlab turgan birlik; null - egasi o'z tanasida. */
    private static Unit keeper;

    private BodySwap() {
    }

    static Unit keeper() {
        return keeper;
    }

    /** O'z tanasidan chiqadi yoki bir botdan boshqasiga o'tadi. Xabar matnini qaytaradi. */
    static String into(Unit target, ServerPlayer owner) {
        if (target.bot == null || target.bot.isDeadOrDying()) return target.name + " hozir o'yinda emas";
        if (owner.isDeadOrDying()) return "Avval qayta tug'iling";
        if (keeper == target) return back(owner);
        if (keeper != null) back(owner);
        trade(owner, target.bot);
        keeper = target;
        target.idleHere();
        target.label = "Tanangizni qo'riqlamoqda";
        target.bot.setInvulnerable(true);
        return target.name + " tanasidasiz";
    }

    static String back(ServerPlayer owner) {
        if (keeper == null) return "Siz o'z tanangizdasiz";
        Unit u = keeper;
        keeper = null;
        if (u.bot == null) return "Tanangiz topilmadi"; // o'rinbosar zarar ko'rmaydi, shuning uchun bunday bo'lmasligi kerak
        u.bot.setInvulnerable(false);
        trade(owner, u.bot);
        u.idleHere();
        return "O'z tanangizga qaytdingiz";
    }

    /** Egasi bot tanasida halok bo'ldi: bot halok bo'ladi, egasi esa o'z tanasida qayta tug'iladi. */
    static void respawned(ServerPlayer owner) {
        if (keeper == null) return;
        Unit u = keeper;
        back(owner);
        if (u.bot != null && u.bot.level() instanceof ServerLevel lv) {
            u.bot.getInventory().clearContent(); // narsalari halok bo'lgan joyda yotibdi
            u.bot.kill(lv);
        }
    }

    /** Keyingi (1) yoki oldingi (-1) bot. */
    static Unit neighbour(Collection<Unit> units, int step) {
        List<Unit> all = new ArrayList<>();
        for (Unit u : units) if (u.bot != null && !u.bot.isDeadOrDying()) all.add(u);
        if (all.isEmpty()) return null;
        int at = all.indexOf(keeper);
        return all.get(at < 0 ? (step > 0 ? 0 : all.size() - 1) : Math.floorMod(at + step, all.size()));
    }

    private static void trade(ServerPlayer a, ServerPlayer b) {
        a.stopRiding();
        b.stopRiding();
        a.closeContainer();
        a.stopUsingItem();
        b.stopUsingItem();
        ServerLevel la = (ServerLevel) a.level(), lb = (ServerLevel) b.level();
        double ax = a.getX(), ay = a.getY(), az = a.getZ(), bx = b.getX(), by = b.getY(), bz = b.getZ();
        float ayaw = a.getYRot(), ap = a.getXRot(), byaw = b.getYRot(), bp = b.getXRot();
        a.teleportTo(lb, bx, by, bz, Set.of(), byaw, bp, true);
        b.teleportTo(la, ax, ay, az, Set.of(), ayaw, ap, true);

        Inventory ia = a.getInventory(), ib = b.getInventory();
        for (int i = 0; i < Math.min(ia.getContainerSize(), ib.getContainerSize()); i++) {
            ItemStack x = ia.getItem(i), y = ib.getItem(i);
            ia.setItem(i, y);
            ib.setItem(i, x);
        }
        int slot = ia.getSelectedSlot();
        ia.setSelectedSlot(ib.getSelectedSlot());
        ib.setSelectedSlot(slot);
        a.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket(ia.getSelectedSlot()));

        float ha = a.getHealth(), hb = b.getHealth();
        a.setHealth(Math.min(hb, a.getMaxHealth()));
        b.setHealth(Math.min(ha, b.getMaxHealth()));
        int fa = a.getFoodData().getFoodLevel(), fb = b.getFoodData().getFoodLevel();
        float sa = a.getFoodData().getSaturationLevel(), sb = b.getFoodData().getSaturationLevel();
        a.getFoodData().setFoodLevel(fb);
        a.getFoodData().setSaturation(sb);
        b.getFoodData().setFoodLevel(fa);
        b.getFoodData().setSaturation(sa);
        List<MobEffectInstance> ea = copy(a), eb = copy(b);
        a.removeAllEffects();
        b.removeAllEffects();
        eb.forEach(a::addEffect);
        ea.forEach(b::addEffect);

        int la1 = a.experienceLevel, lb1 = b.experienceLevel, ta = a.totalExperience, tb = b.totalExperience;
        float pa = a.experienceProgress, pb = b.experienceProgress;
        a.setExperienceLevels(lb1);
        a.experienceProgress = pb;
        a.totalExperience = tb;
        b.setExperienceLevels(la1);
        b.experienceProgress = pa;
        b.totalExperience = ta;
        a.fallDistance = 0;
        b.fallDistance = 0;
        a.inventoryMenu.broadcastFullState();
    }

    private static List<MobEffectInstance> copy(ServerPlayer p) {
        List<MobEffectInstance> out = new ArrayList<>();
        for (MobEffectInstance e : p.getActiveEffects()) out.add(new MobEffectInstance(e));
        return out;
    }
}
