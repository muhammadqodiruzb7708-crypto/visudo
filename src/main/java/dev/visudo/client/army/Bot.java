package dev.visudo.client.army;

import com.mojang.authlib.GameProfile;
import dev.visudo.army.Role;
import java.util.Set;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * An army unit that is a real player: a server-side player with a name, a tab-list entry, a skin slot, an inventory and
 * health like anybody else, but no network connection. It is driven from inside the game: it walks by setting the same
 * input values a keyboard would, hits with the ordinary attack, and shoots with the ordinary bow. Nothing here reaches
 * further than a human player's arm (3 blocks) or draws a bow faster than the game allows.
 */
final class Bot extends ServerPlayer {
    private static final ClientInformation INFO = new ClientInformation("en_us", 5, ChatVisiblity.FULL, true, 0x7f, HumanoidArm.RIGHT, false, true,
        ParticleStatus.MINIMAL);

    final Role role;
    final Nav nav = new Nav(this);
    private final Mover mover = new Mover();
    private final Looker looker = new Looker();

    /** True for a bot that plays survival: it gets no starting kit. */
    boolean survival;
    /** Tick of the last axe hit (the shield of that enemy stays out of use for a while), or -1. */
    int axeAt = -1;
    private boolean mirrorSleep;
    private boolean mirrorDeep;
    private LivingEntity target;
    private double wantX, wantY, wantZ;
    private int wantTicks;
    private double lookX, lookY, lookZ;
    private int lookTicks;
    private long lastPlan = -100;
    private long bowStart;
    private long bowReady;

    private Bot(MinecraftServer server, ServerLevel level, GameProfile profile, Role role) {
        super(server, level, profile, INFO);
        this.role = role;
    }

    /** The in-game name of a unit: UFQ_Soldier_3. At most 16 characters, as the game wants. */
    static String nameOf(Role role, String id) {
        String r = role.key.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + role.key.substring(1);
        String n = "UFQ_" + r + "_" + id;
        return n.length() > 16 ? n.substring(0, 16) : n;
    }

    /**
     * Lets the bot join the game. With a position it stands there; with NaN it stays where the game saved it
     * (or at the world spawn the first time).
     */
    static Bot join(MinecraftServer server, ServerLevel level, String name, Role role, double x, double y, double z, float yaw) {
        return join(server, level, name, role, x, y, z, yaw, false);
    }

    /** As above; a survival bot starts with nothing in its hands and has to make its own tools. */
    static Bot join(MinecraftServer server, ServerLevel level, String name, Role role, double x, double y, double z, float yaw, boolean survival) {
        return join(server, level, name, role, x, y, z, yaw, survival, null);
    }

    /** As above, and a bot with a saved bag gets its things back (the game's own player file is not applied to these players). */
    static Bot join(MinecraftServer server, ServerLevel level, String name, Role role, double x, double y, double z, float yaw, boolean survival,
                    com.google.gson.JsonObject bag) {
        GameProfile profile = UUIDUtil.createOfflineProfile(name);
        Bot bot = new Bot(server, level, profile, role);
        server.getPlayerList().placeNewPlayer(new FakeConnection(PacketFlow.SERVERBOUND), bot, new CommonListenerCookie(profile, 0, INFO, false));
        System.out.println(String.format(java.util.Locale.ROOT, "VISUDO-JOIN %s pos=%.1f,%.1f,%.1f items=%d file=%s", name, bot.getX(), bot.getY(), bot.getZ(), items(bot), dataFile(server, bot.getUUID())));
        ServerLevel at = bot.level() instanceof ServerLevel sl ? sl : level;
        if (!Double.isNaN(x)) bot.teleportTo(at, x, y, z, Set.of(), yaw, 0.0f, true);
        bot.unsetRemoved();
        bot.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        if (bot.getHealth() <= 0.0f) bot.setHealth(bot.getMaxHealth());
        bot.survival = survival;
        if (bag != null && bot.getInventory().isEmpty()) bot.restore(bag);
        if (!survival && bot.getInventory().isEmpty()) bot.kit();
        return bot;
    }

    /** Leaves the game (saving the bot like any player). */
    void leave() {
        stopUsingIfNeeded();
        // A bot that died is "removed" as an entity after a second but stays in the player list until somebody takes it
        // out, so ask the list, not isRemoved().
        if (level() instanceof ServerLevel lv) {
            net.minecraft.server.players.PlayerList list = lv.getServer().getPlayerList();
            int before = items(this);
            if (list.getPlayers().contains(this)) list.remove(this);
            System.out.println("VISUDO-LEAVE " + getGameProfile().name() + " items=" + before + " file=" + dataFile(lv.getServer(), getUUID()));
        }
    }

    /** What the bot carries and wears as JSON (slot or equipment name -> item), or null when it has nothing. */
    com.google.gson.JsonObject snapshot() {
        if (!(level() instanceof ServerLevel lv)) return null;
        com.mojang.serialization.DynamicOps<com.google.gson.JsonElement> ops = lv.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        for (int i = 0; i < 36; i++) put(o, ops, Integer.toString(i), getInventory().getItem(i));
        for (EquipmentSlot sl : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) {
            put(o, ops, sl.getName(), getItemBySlot(sl));
        }
        return o.size() == 0 ? null : o;
    }

    private static void put(com.google.gson.JsonObject o, com.mojang.serialization.DynamicOps<com.google.gson.JsonElement> ops, String key, ItemStack st) {
        if (st.isEmpty()) return;
        ItemStack.CODEC.encodeStart(ops, st).result().ifPresent(e -> o.add(key, e));
    }

    /** Puts a saved bag back (see {@link #snapshot}). */
    void restore(com.google.gson.JsonObject bag) {
        if (!(level() instanceof ServerLevel lv)) return;
        com.mojang.serialization.DynamicOps<com.google.gson.JsonElement> ops = lv.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : bag.entrySet()) {
            ItemStack st = ItemStack.CODEC.parse(ops, e.getValue()).result().orElse(ItemStack.EMPTY);
            if (st.isEmpty()) continue;
            try {
                int slot = Integer.parseInt(e.getKey());
                if (slot >= 0 && slot < 36) getInventory().setItem(slot, st);
            } catch (NumberFormatException ex) {
                for (EquipmentSlot sl : EquipmentSlot.values()) {
                    if (sl.getName().equals(e.getKey())) {
                        setItemSlot(sl, st);
                        break;
                    }
                }
            }
        }
    }

    private static int items(ServerPlayer p) {
        int n = 0;
        net.minecraft.world.entity.player.Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (!inv.getItem(i).isEmpty()) n++;
        return n;
    }

    private static String dataFile(MinecraftServer s, java.util.UUID id) {
        try {
            java.nio.file.Path f = s.getWorldPath(net.minecraft.world.level.storage.LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
            return java.nio.file.Files.exists(f) ? "yes:" + java.nio.file.Files.size(f) : "no";
        } catch (java.io.IOException | RuntimeException e) {
            return "err:" + e.getClass().getSimpleName();
        }
    }

    /** True while the unit counts as asleep because its owner sleeps (it has no bed of its own). */
    boolean mirrorsSleep() {
        return mirrorSleep;
    }

    boolean mirrorsDeep() {
        return mirrorDeep;
    }

    /** The unit sleeps (deeply, once the owner's sleep counted as long enough) exactly while its owner does. */
    void mirrorSleep(boolean asleep, boolean deep) {
        mirrorSleep = asleep;
        mirrorDeep = asleep && deep;
    }

    @Override
    public boolean isSleeping() {
        return mirrorSleep || super.isSleeping();
    }

    @Override
    public boolean isSleepingLongEnough() {
        return mirrorSleep ? mirrorDeep : super.isSleepingLongEnough();
    }

    /** Units never hurt each other: an arrow that hits a friend in the line of fire does nothing. */
    @Override
    public boolean hurtServer(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (source.getEntity() instanceof Bot) return false;
        return super.hurtServer(level, source, amount);
    }

    private void kit() {
        switch (role) {
            case SOLDIER -> {
                getInventory().setItem(0, new ItemStack(Items.STONE_SWORD));
                armor(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
            }
            case ARCHER -> {
                getInventory().setItem(0, new ItemStack(Items.BOW));
                getInventory().add(new ItemStack(Items.ARROW, 64));
                armor(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS);
            }
            case WORKER -> {
                getInventory().setItem(0, new ItemStack(Items.IRON_PICKAXE));
                getInventory().setItem(1, new ItemStack(Items.IRON_SHOVEL));
            }
        }
        getInventory().setSelectedSlot(0);
    }

    private void armor(net.minecraft.world.item.Item head, net.minecraft.world.item.Item chest, net.minecraft.world.item.Item legs,
        net.minecraft.world.item.Item feet) {
        setItemSlot(EquipmentSlot.HEAD, new ItemStack(head));
        setItemSlot(EquipmentSlot.CHEST, new ItemStack(chest));
        setItemSlot(EquipmentSlot.LEGS, new ItemStack(legs));
        setItemSlot(EquipmentSlot.FEET, new ItemStack(feet));
    }

    // ---- what the unit code uses (the same names a mob would have) ----

    Nav getNavigation() {
        return nav;
    }

    Mover getMoveControl() {
        return mover;
    }

    Looker getLookControl() {
        return looker;
    }

    void setTarget(LivingEntity e) {
        target = e;
    }

    LivingEntity getTarget() {
        return target;
    }

    /** Straight-line walk towards a point for the next few ticks, whatever the route says. */
    final class Mover {
        void setWantedPosition(double x, double y, double z, double speed) {
            wantX = x;
            wantY = y;
            wantZ = z;
            wantTicks = 10;
        }
    }

    final class Looker {
        void setLookAt(double x, double y, double z) {
            lookX = x;
            lookY = y;
            lookZ = z;
            lookTicks = 6;
        }
    }

    /** Moves to a new place at once (used to catch up with a far-away owner). */
    void warp(ServerLevel lv, double x, double y, double z) {
        teleportTo(lv, x, y, z, Set.of(), getYRot(), getXRot(), true);
        nav.stop();
    }

    // ---- the tick ----

    @Override
    public void tick() {
        ServerLevel lv = (ServerLevel) level();
        if (lv.getServer().getTickCount() % 10 == 0) {
            connection.resetPosition();
            lv.getChunkSource().move(this);
        }
        drive(lv);
        double y0 = getY();
        try {
            super.tick();
            doTick();
        } catch (NullPointerException ignored) {
            // A piece that only exists for a connected client is missing; a bot does not need it.
        }
        trackFall(y0);
    }

    /**
     * The game counts a player's fall from the client's movement packets, and a bot sends none, so its fall distance stayed 0
     * and a mace never got its smash bonus. The distance is counted here the way the game does (no damage is added: bots
     * have always been spared fall damage).
     */
    private void trackFall(double y0) {
        if (onGround() || isInWater() || isInLava() || onClimbable() || isFallFlying() || isPassenger()) {
            fallDistance = 0.0;
        } else if (getY() < y0) {
            fallDistance += y0 - getY();
        }
    }

    private void drive(ServerLevel lv) {
        xxa = 0.0f;
        zza = 0.0f;
        setJumping(false);
        if (isDeadOrDying() || isSleeping()) return;
        if (tickCount % 100 == 1) supply();
        if (target != null && (!target.isAlive() || target.level() != lv)) target = null;
        if (target != null) {
            fight(lv, target);
        } else {
            stopUsingIfNeeded();
            if (wantTicks > 0) {
                wantTicks--;
                walkTo(wantX, wantZ, wantY, 1.0f, false);
            } else if (!nav.isDone()) {
                nav.drive();
            } else {
                setSprinting(false);
            }
        }
        if (lookTicks > 0) {
            lookTicks--;
            faceTo(lookX, lookY, lookZ);
        }
    }

    /** Units do not starve and archers do not run out of arrows: the game's rules for hunger and ammunition stay, the stock is refilled. */
    private void supply() {
        getFoodData().setFoodLevel(20);
        if (!survival && role == Role.ARCHER && getInventory().countItem(Items.ARROW) < 16) getInventory().add(new ItemStack(Items.ARROW, 64));
    }

    private void stopUsingIfNeeded() {
        if (isUsingItem()) stopUsingItem();
    }

    /** Turns towards (x, z) and presses "forward"; jumps when something is in the way or the next cell is higher. */
    void walkTo(double x, double z, double wantY, float speed, boolean sprint) {
        double dx = x - getX(), dz = z - getZ();
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        setYRot(yaw);
        setYHeadRot(yaw);
        zza = speed;
        setSprinting(sprint && speed > 0.9f && getFoodData().getFoodLevel() > 6);
        if (onGround() && (horizontalCollision || wantY > getY() + 0.55)) setJumping(true);
        else if (isInWater() && wantY >= getY() - 0.3) setJumping(true); // wading: keep the head above the water
    }

    /** Turns head and body to look at a point. */
    void faceTo(double x, double y, double z) {
        double dx = x - getX(), dy = y - getEyeY(), dz = z - getZ();
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        setYRot(yaw);
        setXRot(pitch);
        setYHeadRot(yaw);
    }

    // ---- fighting ----

    private void fight(ServerLevel lv, LivingEntity t) {
        double cx = t.getX(), cy = t.getY() + t.getBbHeight() * 0.6, cz = t.getZ();
        if (role == Role.ARCHER && getMainHandItem().is(Items.BOW)) {
            double d = Math.sqrt(distanceToSqr(t));
            if (d <= 22.0 && hasLineOfSight(t)) {
                faceTo(cx, cy + 0.0030 * d * d, cz);
                if (d < 5.0) zza = -1.0f; // back away from a close enemy while shooting
                drawBow(lv);
                return;
            }
            stopUsingIfNeeded();
            chase(t);
            return;
        }
        AABB bb = t.getBoundingBox();
        double reach = entityInteractionRange() - 0.2;
        double d2 = bb.distanceToSqr(getEyePosition());
        faceTo(cx, cy, cz);
        if (d2 <= reach * reach) {
            if (d2 > 2.0 * 2.0) zza = 0.5f;
            if (!Arsenal.strike(this, t, Math.sqrt(d2), reach) && getAttackStrengthScale(0.5f) >= 1.0f) {
                attack(t);
                swing(InteractionHand.MAIN_HAND);
            }
        } else {
            Arsenal.ready(this);
            chase(t);
            faceTo(cx, cy, cz);
        }
    }

    private void chase(LivingEntity t) {
        double dh = Math.hypot(t.getX() - getX(), t.getZ() - getZ());
        if (dh < 6.0 && Math.abs(t.getY() - getY()) < 1.6 && hasLineOfSight(t)) {
            walkTo(t.getX(), t.getZ(), t.getY(), 1.0f, true);
            return;
        }
        if ((nav.isDone() || tickCount - lastPlan >= 10) && Nav.reserve((ServerLevel) level())) {
            nav.moveTo(t.getX(), t.getY(), t.getZ(), 1.2);
            lastPlan = tickCount;
        }
        nav.drive();
    }

    private void drawBow(ServerLevel lv) {
        ItemStack held = getMainHandItem();
        if (!held.is(Items.BOW)) return;
        if (!isUsingItem()) {
            if (tickCount >= bowReady) {
                gameMode.useItem(this, lv, held, InteractionHand.MAIN_HAND);
                bowStart = tickCount;
            }
        } else if (tickCount - bowStart >= 20) {
            releaseUsingItem();
            bowReady = tickCount + 6L;
        }
    }

    /** Where the bot looks from. */
    Vec3 eye() {
        return getEyePosition();
    }
}
