package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.ElytraControl;
import dev.visudo.core.ElytraPhysics;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.V3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Elytra helper with two modes. "Boshqarish" (control) steers the glide with the movement keys: forward goes where you
 * look, back/left/right/jump/sneak go the other ways, and with no key held you hover. Every tick it hands the game the
 * velocity that makes the game's own glide rules move you by the wanted step, so nothing is faked: the game still does
 * the moving and the collisions. "Oddiy" (plain) keeps the vanilla physics and only adds the take-off and an automatic
 * firework rocket when you are slow. Both modes can start the glide for you (the jump key is pressed, like you would).
 * For your own world or server.
 */
public final class ElytraFlyModule extends Module {
    private static final String CONTROL = "Boshqarish", PLAIN = "Oddiy";

    private final ChoiceSetting mode = add(new ChoiceSetting("mode", "Boshqarish: tugmalar bilan uchish. Oddiy: o'yin fizikasi, faqat avto-uchish va raketa.", CONTROL, CONTROL, PLAIN));
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Boshqarishdagi tezlik (blok/tik). Sprint bosilsa 1.6 baravar.", 1.0, 0.2, 3.0));
    private final DoubleSetting vspeed = add(new DoubleSetting("vertical-speed", "Tepaga (sakrash) va pastga (cho'kish) tezlik (blok/tik).", 0.6, 0.1, 2.0));
    private final DoubleSetting accel = add(new DoubleSetting("accel", "Tezlik bir tikda eng ko'pi bilan qancha o'zgaradi (kichik = silliq).", 0.15, 0.02, 1.0));
    private final BoolSetting hover = add(new BoolSetting("hover", "Tugma bosilmasa havoda to'xtab turadi (o'chiq bo'lsa o'yin fizikasi).", true));
    private final BoolSetting follow = add(new BoolSetting("follow-pitch", "Oldinga uchganda qaragan tomonga (tepa/past) ham boradi.", true));
    private final BoolSetting takeoff = add(new BoolSetting("takeoff", "Elytra kiyilgan bo'lsa havoda o'zi uchishni boshlaydi (yerda W bosilsa sakraydi).", true));
    private final BoolSetting guard = add(new BoolSetting("crash-guard", "Devorga urilishdan oldin sekinlashib to'xtaydi.", true));
    private final BoolSetting rockets = add(new BoolSetting("auto-firework", "Oddiy rejimda: W bosilganda va sekin bo'lsa o'zi raketa ishlatadi.", true));
    private final DoubleSetting rocketSpeed = add(new DoubleSetting("rocket-speed", "Shu tezlikdan sekin bo'lsa raketa ishlatadi (blok/tik).", 0.8, 0.1, 2.0));
    private final IntSetting minDurability = add(new IntSetting("min-durability", "Elytra chidamliligi shu foizdan tushsa modul o'zini o'chiradi.", 5, 0, 50));
    private final Place.Hand hand = new Place.Hand();
    private int pulse, wait, rocketWait;
    private boolean pulsing, warnedNoElytra;
    private int rocketCount, steered, braked;
    private double lastSpeed;

    public ElytraFlyModule() {
        super("elytra-fly", "Elytra bilan tugmalar orqali uchish, avto-uchish va avto-raketa.", Category.MOVEMENT);
        group("Tugmalar bilan uchish", speed, vspeed, accel, hover, follow);
        group("Raketa", rockets, rocketSpeed);
        showIf(() -> mode.get().equals(CONTROL), speed, vspeed, accel, hover, follow);
        showIf(() -> mode.get().equals(PLAIN), rockets);
        showIf(() -> mode.get().equals(PLAIN) && rockets.get(), rocketSpeed);
    }

    /** Rockets used since the module was switched on. */
    public int rockets() {
        return rocketCount;
    }

    /** Ticks in which the keys steered the glide. */
    public int steered() {
        return steered;
    }

    /** Ticks in which the crash guard slowed the flight down. */
    public int braked() {
        return braked;
    }

    /** Speed (blocks per tick) at the last tick of flight. */
    public double lastSpeed() {
        return lastSpeed;
    }

    @Override
    protected void onEnable() {
        pulse = wait = rocketWait = 0;
        pulsing = warnedNoElytra = false;
        rocketCount = steered = braked = 0;
        lastSpeed = 0;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (pulsing) mc.options.keyJump.setDown(false);
        pulsing = false;
        hand.restore(mc.player);
    }

    private static boolean wearing(LocalPlayer p) {
        return Inv.path(p.getItemBySlot(EquipmentSlot.CHEST)).equals("elytra");
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) return;
        if (pulsing) { // the jump key was pressed for one tick to start the glide: let go again
            mc.options.keyJump.setDown(false);
            pulsing = false;
        }
        if (wait > 0) wait--;
        if (rocketWait > 0) rocketWait--;
        boolean typing = mc.screen != null;
        boolean forwardKey = !typing && mc.options.keyUp.isDown();

        if (!wearing(p)) {
            if (!warnedNoElytra && !p.onGround() && p.getDeltaMovement().y < -0.3) {
                warnedNoElytra = true;
                Chat.info("Elytra kiyilmagan.");
            }
            return;
        }
        ItemStack wing = p.getItemBySlot(EquipmentSlot.CHEST);
        if (Inv.durability(wing) * 100.0 < minDurability.get()) {
            Chat.info("Elytra eskirdi, elytra-fly o'chdi.");
            Modules.setEnabled(this, false);
            return;
        }

        if (!p.isFallFlying()) {
            if (takeoff.get() && !typing && wait == 0 && !mc.options.keyJump.isDown() && !p.isInWater() && !p.isPassenger()
                && !p.getAbilities().flying) {
                boolean falling = !p.onGround() && p.getDeltaMovement().y < 0;
                boolean hop = p.onGround() && forwardKey;
                if (falling || hop) { // a one tick press of the jump key: the game starts the glide (or jumps) like it does for you
                    mc.options.keyJump.setDown(true);
                    pulsing = true;
                    wait = falling ? 8 : 12;
                }
            }
            return;
        }
        warnedNoElytra = false;

        if (mode.get().equals(PLAIN)) {
            plain(mc, p, forwardKey);
            return;
        }
        control(mc, p, typing);
    }

    private void plain(Minecraft mc, LocalPlayer p, boolean forwardKey) {
        lastSpeed = p.getDeltaMovement().length();
        if (!rockets.get() || !forwardKey || rocketWait > 0 || lastSpeed >= rocketSpeed.get()) return;
        InteractionHand use;
        if (p.getOffhandItem().is(net.minecraft.world.item.Items.FIREWORK_ROCKET)) {
            use = InteractionHand.OFF_HAND;
        } else {
            int slot = -1;
            for (int i = 0; i < 9 && slot < 0; i++) if (p.getInventory().getItem(i).is(net.minecraft.world.item.Items.FIREWORK_ROCKET)) slot = i;
            if (slot < 0) return;
            hand.select(p, slot);
            use = InteractionHand.MAIN_HAND;
        }
        InteractionResult r = mc.gameMode.useItem(p, use);
        hand.restore(p);
        rocketWait = 30;
        if (r instanceof InteractionResult.Success) rocketCount++;
    }

    private void control(Minecraft mc, LocalPlayer p, boolean typing) {
        int forward = 0, strafe = 0, vertical = 0;
        boolean sprint = false;
        if (!typing) {
            forward = (mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0);
            strafe = (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0);
            vertical = (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0);
            sprint = mc.options.keySprint.isDown();
        }
        boolean input = forward != 0 || strafe != 0 || vertical != 0;
        Vec3 d = p.getDeltaMovement();
        lastSpeed = d.length();
        if (!input && !hover.get()) return; // vanilla physics

        Vec3 lv = p.getLookAngle();
        V3 look = new V3(lv.x, lv.y, lv.z);
        double s = speed.get() * (sprint ? 1.6 : 1.0);
        V3 want = ElytraControl.desired(look, p.getYRot(), forward, strafe, vertical, s, vspeed.get(), follow.get());
        V3 vel = ElytraControl.approach(new V3(d.x, d.y, d.z), want, accel.get());

        double len = vel.length();
        if (guard.get() && len > 0.02) {
            V3 dir = vel.times(1.0 / len);
            double reach = Math.max(8.0, len * 8 + 3);
            double free = reach;
            AABB box = p.getBoundingBox();
            for (double t = 0.5; t <= reach; t += 0.5) {
                if (!mc.level.noCollision(p, box.move(dir.x() * t, dir.y() * t, dir.z() * t))) {
                    free = t - 0.5;
                    break;
                }
            }
            double limit = ElytraControl.brakeLimit(free, len);
            if (vertical < 0 && dir.y() < -0.5) limit = Math.max(limit, Math.min(len, 0.2)); // sneaking down: settle on the ground slowly
            if (limit < len) {
                vel = dir.times(limit);
                braked++;
            }
        }
        double gravity = p.getAttributeValue(Attributes.GRAVITY);
        V3 start = ElytraPhysics.solve(vel, look, Math.toRadians(p.getXRot()), gravity);
        p.setDeltaMovement(start.x(), start.y(), start.z());
        steered++;
    }
}
