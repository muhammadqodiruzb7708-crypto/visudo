package dev.visudo.client.army;

import com.mojang.authlib.GameProfile;
import dev.visudo.army.Role;
import java.util.Set;
import net.minecraft.core.BlockPos;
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
    /** Shu tickda bir marta sakraydi (ustun qurayotgan ishchi uchun). */
    boolean hop;
    /** Ovqat yeyapti: qo'lidagi narsani ishlatish to'xtatilmaydi. */
    boolean eating;
    /** Qalqonni ko'tarib turibdi. */
    boolean guarding;
    /** Shu tickda: yugurib yoki jar chetida egilib yuradi. */
    boolean dash, creep;
    /** Yo'l chetlari allaqachon hisobga olingan (yoki ataylab sakraladi): jar cheti qo'riqchisi aralashmaydi. */
    boolean sure;
    /** Yo'lda o'zi qo'ygan bloklar: ularni bemalol kovlashi mumkin. */
    final Set<Long> own = new java.util.HashSet<>();
    /** Mashq jangidagi raqibi va shu holat amal qiladigan oxirgi tick. */
    java.util.UUID sparWith;
    int sparUntil;
    /** Elitrada uchish holati (qarang: Wings). */
    boolean flying;
    int flyTicks, rocketAt, noFlyUntil;
    float flyYaw, flyPitch;
    /** O'zi ochgan eshiklar va oxirgi marta tugma bosgan payti. */
    final java.util.List<Gate.Opened> opened = new java.util.ArrayList<>();
    int pressedAt = -100;
    /** Yiqilayotganda ostiga quyilgan suv: qo'ngach qaytarib olinadi. */
    private BlockPos splash;
    private int splashAt;
    /** Kritik zarba uchun oxirgi sakrash. */
    int leapAt = -100;
    private boolean mirrorSleep;
    private boolean mirrorDeep;
    private LivingEntity target;
    private double wantX, wantY, wantZ;
    private int wantTicks;
    private float wantSpeed = 1.0f;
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
        if (!survival && bot.getInventory().isEmpty()) bot.kit(ArmyHub.kit());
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

    /** Boshlang'ich jihoz. "basic" dan boshqasi askarga qalqon, bolta va oltin olma ham beradi, netherite esa gurzi (mace) ham. */
    private void kit(String tier) {
        if (!tier.equals("basic") && role != Role.WORKER) {
            String t = tier.equals("diamond") || tier.equals("netherite") ? tier : "iron";
            armor(item(t + "_helmet"), item(t + "_chestplate"), item(t + "_leggings"), item(t + "_boots"));
            if (role == Role.SOLDIER) {
                getInventory().setItem(0, new ItemStack(item(t + "_sword")));
                getInventory().setItem(1, new ItemStack(item(t + "_axe")));
                getInventory().setItem(2, new ItemStack(item(t + "_spear")));
                if (t.equals("netherite")) getInventory().setItem(3, new ItemStack(Items.MACE));
                setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
            } else {
                getInventory().setItem(0, new ItemStack(Items.BOW));
                getInventory().setItem(1, new ItemStack(item(t + "_sword")));
                getInventory().add(new ItemStack(Items.ARROW, 64));
            }
            getInventory().add(new ItemStack(Items.GOLDEN_APPLE, 8));
            getInventory().add(new ItemStack(Items.WATER_BUCKET)); // balanddan yiqilsa, ostiga quyadi
            if (!t.equals("iron")) { // olmos va netherite askarlar ucha oladi
                getInventory().add(new ItemStack(Items.ELYTRA));
                getInventory().add(new ItemStack(Items.FIREWORK_ROCKET, 64));
            }
            getInventory().setSelectedSlot(0);
            return;
        }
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
                getInventory().setItem(2, new ItemStack(Items.IRON_AXE));
            }
        }
        getInventory().setSelectedSlot(0);
    }

    private static net.minecraft.world.item.Item item(String name) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(name));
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
            wantSpeed = (float) Math.min(1.0, speed);
        }

        void halt() {
            wantTicks = 0;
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
        Wings.fold(this);
        teleportTo(lv, x, y, z, Set.of(), getYRot(), getXRot(), true);
        resetFallDistance();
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
        if (lv.getChunkSource().getChunkNow(getBlockX() >> 4, getBlockZ() >> 4) == null) { // oddiy o'yinchidek: joy yuklanguncha qimirlamaydi, yo'qsa bo'shliqqa tushib ketadi
            setDeltaMovement(Vec3.ZERO);
            resetFallDistance();
            return;
        }
        drive(lv);
        Gate.behind(this, lv);
        if (isChangingDimension()) hasChangedDimension(); // buni odatda klient tasdiqlaydi
        clutch(lv);
        double x0 = getX(), y0 = getY(), z0 = getZ();
        try {
            super.tick();
            doTick();
        } catch (NullPointerException ignored) {
            // A piece that only exists for a connected client is missing; a bot does not need it.
        }
        // yiqilishni server klient paketlaridan hisoblaydi, botda ular yo'q: hisob shu yerda beriladi, zarari har kimnikidek
        doCheckFallDamage(getX() - x0, getY() - y0, getZ() - z0, onGround());
        // yurishdan charchashni server klient paketlaridan hisoblaydi, botda ular yo'q
        if (survival && (isSprinting() || isInWater())) {
            double d = Math.hypot(getX() - x0, getZ() - z0);
            if (d < 2) causeFoodExhaustion((float) (d * (isInWater() ? 0.01 : 0.1)));
        }
    }

    /**
     * Balanddan yiqilayotganda yerga yetmasdan ostiga chelakdan suv quyadi, qo'ngach suvni qaytarib oladi. Chelagi bo'lmasa yoki
     * Netherda (suv bug'lanib ketadi) zarar oladi.
     */
    private void clutch(ServerLevel lv) {
        if (splash != null && splash.distToCenterSqr(position()) > 64) splash = null; // boshqa joyga ko'chgan
        if (splash != null) {
            boolean ours = lv.getFluidState(splash).isSource() && lv.getFluidState(splash).is(net.minecraft.tags.FluidTags.WATER);
            if (!ours || tickCount - splashAt > 60 || isDeadOrDying()) {
                splash = null;
            } else if (onGround() || isInWater()) {
                if (tickCount - splashAt < 3) return;
                int i = slotOf(Items.BUCKET);
                if (i < 0) return;
                faceTo(splash.getX() + 0.5, splash.getY() + 0.5, splash.getZ() + 0.5);
                getInventory().setSelectedSlot(i);
                gameMode.useItem(this, lv, getMainHandItem(), InteractionHand.MAIN_HAND);
                swing(InteractionHand.MAIN_HAND);
            }
            return;
        }
        if (onGround() || fallDistance < 3 || isInWater() || isFallFlying() || onClimbable() || lv.dimension() == net.minecraft.world.level.Level.NETHER) return;
        BlockPos p = BlockPos.containing(getX(), getY(), getZ());
        for (int i = 0; i < 4 && Delver.open(lv, p); i++) p = p.below();
        double gap = getY() - p.getY() - 1;
        if (Delver.open(lv, p) || gap > 2.7) return;
        int i = slotOf(Items.WATER_BUCKET);
        if (i < 0) return;
        stopUsingItem();
        getInventory().setSelectedSlot(i);
        setXRot(90);
        gameMode.useItem(this, lv, getMainHandItem(), InteractionHand.MAIN_HAND);
        swing(InteractionHand.MAIN_HAND);
        if (lv.getFluidState(p.above()).is(net.minecraft.tags.FluidTags.WATER)) splash = p.above();
        else if (lv.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) splash = p;
        splashAt = tickCount;
    }

    /** Shu buyum turgan tezkor katak (sumkada bo'lsa, oltinchi katakka olinadi), yo'q bo'lsa -1. */
    int slotOf(net.minecraft.world.item.Item it) {
        for (int i = 0; i < 36; i++) {
            if (!getInventory().getItem(i).is(it)) continue;
            if (i < 9) return i;
            ItemStack a = getInventory().getItem(i);
            getInventory().setItem(i, getInventory().getItem(5));
            getInventory().setItem(5, a);
            return 5;
        }
        return -1;
    }

    private void drive(ServerLevel lv) {
        xxa = 0.0f;
        zza = 0.0f;
        setJumping(false);
        if (isDeadOrDying() || isSleeping()) return;
        if (tickCount % 100 == 1) supply();
        if (target != null && (!target.isAlive() || target.level() != lv)) target = null;
        if (target != null) {
            Wings.fold(this);
            fight(lv, target);
        } else if (flying) {
            stopUsingIfNeeded();
            setYRot(flyYaw);
            setYHeadRot(flyYaw);
            setXRot(flyPitch);
        } else {
            stopUsingIfNeeded();
            if (wantTicks > 0) {
                wantTicks--;
                walkTo(wantX, wantZ, wantY, wantSpeed, dash);
            } else if (!nav.isDone()) {
                nav.drive();
            } else {
                setSprinting(false);
            }
        }
        if (!creep && !sure && onGround() && !onClimbable() && cliff(lv)) {
            creep = true;
            if (!hop) setJumping(false); // jar ustiga sakrab ketmasin
        }
        if (isShiftKeyDown() != creep) setShiftKeyDown(creep);
        dash = creep = sure = false;
        if (isInLava()) setJumping(true);
        if (hop) {
            hop = false;
            if (onGround()) setJumping(true);
        }
        feel(lv);
        if (lookTicks > 0) {
            lookTicks--;
            float was = getYRot();
            faceTo(lookX, lookY, lookZ);
            if (zza != 0 || xxa != 0) { // boshqa tomonga qarab tursa ham, borayotgan tomoniga yuraveradi
                double d = Math.toRadians(was - getYRot());
                float f = zza, l = xxa;
                zza = (float) (f * Math.cos(d) + l * Math.sin(d));
                xxa = (float) (l * Math.cos(d) - f * Math.sin(d));
                if (zza < 0.7f) setSprinting(false);
            }
        } else if (survival && target == null && lv.dimension() == net.minecraft.world.level.Level.END) {
            setXRot(60.0f); // endermenning ko'ziga qaramaslik uchun
        }
        if (survival && !stare && lv.dimension() != net.minecraft.world.level.Level.OVERWORLD && meetsEyes(lv)) setXRot(80.0f);
        stare = false;
    }

    // ---- sezgilar: turtki, tovush, qaltis zarba ----

    /** Oxirgi turtgan odam yoki mob va shu payt; hozir quloq solayotgan tomoni. */
    private net.minecraft.world.entity.Entity toucher;
    private int touchedAt = -100, heardAt = -100;
    private Vec3 heard;

    /** O'yin ikki jism to'qnashganda chaqiradi: bot turtilganini sezadi. */
    @Override
    public void push(net.minecraft.world.entity.Entity e) {
        super.push(e);
        if (e instanceof LivingEntity && e != this) {
            toucher = e;
            touchedAt = tickCount;
        }
    }

    /**
     * Qulog'i: o'yinning o'z tebranish tizimi (sculk va warden eshitadigan) 16 blok ichidagi qadam, eshik, portlash, o'q ovozini
     * yetkazadi. Egilib yurgan eshitilmaydi. Kimning tovushi ekani eslab qolinadi, bo'sh turgan bot o'sha tomonga qaraydi.
     */
    private final class Ear implements net.minecraft.world.level.gameevent.GameEventListener {
        private final net.minecraft.world.level.gameevent.PositionSource at = new net.minecraft.world.level.gameevent.EntityPositionSource(Bot.this, getEyeHeight());

        @Override
        public net.minecraft.world.level.gameevent.PositionSource getListenerSource() {
            return at;
        }

        @Override
        public int getListenerRadius() {
            return (int) Sight.HEAR;
        }

        @Override
        public boolean handleGameEvent(ServerLevel lv, net.minecraft.core.Holder<net.minecraft.world.level.gameevent.GameEvent> what, net.minecraft.world.level.gameevent.GameEvent.Context by, Vec3 pos) {
            net.minecraft.world.entity.Entity e = by.sourceEntity();
            if (e == Bot.this || e != null && e.isSteppingCarefully()) return false;
            if (e != null) {
                if (voices.size() > 200) voices.values().removeIf(t -> tickCount - t > 100);
                voices.put(e.getId(), tickCount);
            }
            if (!(e instanceof Bot) && tickCount - heardAt >= 20) {
                heardAt = tickCount;
                heard = pos;
            }
            return true;
        }
    }

    private final java.util.Map<Integer, Integer> voices = new java.util.HashMap<>();
    private final net.minecraft.world.level.gameevent.DynamicGameEventListener<Ear> ear = new net.minecraft.world.level.gameevent.DynamicGameEventListener<>(new Ear());

    @Override
    public void updateDynamicGameEventListener(java.util.function.BiConsumer<net.minecraft.world.level.gameevent.DynamicGameEventListener<?>, ServerLevel> c) {
        if (level() instanceof ServerLevel lv) c.accept(ear, lv);
    }

    /** Oxirgi uch soniyada shu jonzotning tovushini eshitdimi. */
    boolean hears(net.minecraft.world.entity.Entity e) {
        return tickCount - voices.getOrDefault(e.getId(), -1000) < 60;
    }

    /** Kim turtganini biladi: turtganiga qaraydi, yo'lida turgan bo'lsa o'zi chetga suriladi. Ishi bor bot faqat davom etadi. */
    private void feel(ServerLevel lv) {
        boolean free = target == null && !flying && lookTicks == 0 && wantTicks == 0 && nav.isDone() && !isUsingItem();
        if (!free) return;
        if (toucher != null && tickCount - touchedAt < 30 && toucher.isAlive() && toucher.level() == lv && distanceToSqr(toucher) < 9) {
            looker.setLookAt(toucher.getX(), toucher.getEyeY(), toucher.getZ());
            if (toucher instanceof Bot || tickCount - touchedAt > 8) return;
            Vec3 go = toucher.getDeltaMovement(); // itarayotgan tomonidan yonga: yo'lni bo'shatadi
            double dx = getX() - toucher.getX(), dz = getZ() - toucher.getZ(), n = Math.max(0.01, Math.hypot(dx, dz)), side = go.x * dz - go.z * dx > 0 ? 1 : -1;
            mover.setWantedPosition(getX() + dx / n * 0.6 - dz / n * side, getY(), getZ() + dz / n * 0.6 + dx / n * side, 0.7);
            wantTicks = 6;
        } else if (heard != null && tickCount - heardAt < 25 && distanceToSqr(heard) < Sight.HEAR * Sight.HEAR) {
            looker.setLookAt(heard.x, heard.y, heard.z);
        }
    }

    /** Shu tickda ataylab endermenga qaraydi (marvarid uchun jahlini chiqaradi). */
    boolean stare;

    /** Nigohi biror endermenning ko'ziga tushyaptimi: o'yin qoidasidan to'rt barobar kengroq olinadi. */
    private boolean meetsEyes(ServerLevel lv) {
        Vec3 view = getViewVector(1.0f).normalize();
        for (var e : lv.getEntitiesOfClass(net.minecraft.world.entity.monster.EnderMan.class, getBoundingBox().inflate(64, 32, 64), x -> x.isAlive() && x != target && x.getTarget() == null)) {
            Vec3 to = new Vec3(e.getX() - getX(), e.getEyeY() - getEyeY(), e.getZ() - getZ());
            double len = to.length();
            if (len > 0.5 && view.dot(to.normalize()) > 1.0 - 0.1 / len) return true;
        }
        return false;
    }

    /** Oldida lava yoki zarar yetkazadigan balandlik (uch blokdan ko'p) bor: egilib yursa, chetidan tushib ketmaydi. */
    private boolean cliff(ServerLevel lv) {
        if (zza == 0 && xxa == 0) return false;
        double r = Math.toRadians(getYRot()), vx = -Math.sin(r) * zza + Math.cos(r) * xxa, vz = Math.cos(r) * zza + Math.sin(r) * xxa, n = Math.hypot(vx, vz);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (double k = 0.5; k <= 1.0; k += 0.5) {
            p.set(getX() + vx / n * k, getY() + 0.05, getZ() + vz / n * k);
            if (!Delver.open(lv, p) || lv.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER) || lv.getBlockState(p).is(net.minecraft.tags.BlockTags.CLIMBABLE)) return false;
            for (int i = 0; ; i++) {
                if (lv.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) return true;
                if (lv.getBlockState(p).is(net.minecraft.tags.BlockTags.CLIMBABLE)) return false; // narvon: ushlanib tushadi
                if (!Delver.open(lv, p) || !lv.getFluidState(p).isEmpty()) break;
                if (i > 4) return true;
                p.move(0, -1, 0);
            }
        }
        return false;
    }

    /** Units do not starve and archers do not run out of arrows: the game's rules for hunger and ammunition stay, the stock is refilled. */
    private void supply() {
        if (!survival) getFoodData().setFoodLevel(20);
        if (!survival && role == Role.ARCHER && getInventory().countItem(Items.ARROW) < 16) getInventory().add(new ItemStack(Items.ARROW, 64));
        int rockets = survival ? 0 : getInventory().countItem(Items.FIREWORK_ROCKET);
        if (rockets > 0 && rockets < 32) getInventory().add(new ItemStack(Items.FIREWORK_ROCKET, 32));
    }

    /** Ikki blok atrofida zarar yetkazadigan jar yoki lava bor: sakrab jang qilinmaydi. */
    boolean brink() {
        ServerLevel lv = (ServerLevel) level();
        BlockPos f = Delver.feet(this);
        for (int x = -2; x <= 2; x += 2) {
            for (int z = -2; z <= 2; z += 2) {
                BlockPos p = f.offset(x, 0, z);
                if (!Delver.open(lv, p)) continue;
                for (int i = 0; i <= 4 && Delver.open(lv, p); i++, p = p.below()) if (i == 4 || lv.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) return true;
            }
        }
        return false;
    }

    private void stopUsingIfNeeded() {
        if (isUsingItem() && !eating && !guarding) stopUsingItem();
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
        if (heal(lv, t)) return;
        if (role == Role.ARCHER && getMainHandItem().is(Items.BOW)) {
            double d = Math.sqrt(distanceToSqr(t));
            if (d <= 22.0 && hasLineOfSight(t)) {
                faceTo(cx, cy + 0.0030 * d * d, cz);
                if (friendAhead(lv, t, d)) { // o'q yo'lida o'z odamimiz: yon tomonga o'tib otadi
                    stopUsingIfNeeded();
                    xxa = getId() % 2 == 0 ? 1.0f : -1.0f;
                    return;
                }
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
            if (guardUp(lv, t)) return;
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

    boolean spars(LivingEntity with) {
        return with.getUUID().equals(sparWith) && tickCount <= sparUntil;
    }

    private boolean friendAhead(ServerLevel lv, LivingEntity t, double d) {
        Vec3 from = getEyePosition(), to = new Vec3(t.getX(), t.getY(0.6), t.getZ());
        for (net.minecraft.world.entity.player.Player p : lv.players()) {
            if (p == this || p == t || p.isSpectator() || p.distanceToSqr(this) > d * d) continue;
            if (p.getBoundingBox().inflate(0.4).clip(from, to).isPresent()) return true;
        }
        return false;
    }

    /** Jon 40 foizdan kamaysa, orqaga chekinib oltin olma yeydi. true - shu tickda jang qilinmaydi. */
    private boolean heal(ServerLevel lv, LivingEntity t) {
        if (isUsingItem() && getUseItem().is(Items.GOLDEN_APPLE)) {
            faceTo(t.getX(), t.getEyeY(), t.getZ());
            zza = -1.0f;
            return true;
        }
        if (getHealth() > getMaxHealth() * 0.4f) return false;
        for (int i = 0; i < 36; i++) {
            if (!getInventory().getItem(i).is(Items.GOLDEN_APPLE)) continue;
            stopUsingIfNeeded();
            if (i > 8) {
                ItemStack a = getInventory().getItem(i);
                getInventory().setItem(i, getInventory().getItem(8));
                getInventory().setItem(8, a);
                i = 8;
            }
            getInventory().setSelectedSlot(i);
            gameMode.useItem(this, lv, getMainHandItem(), InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    /** Zarbalar orasida qalqonni ko'taradi, urish payti kelganda tushiradi. true - hozir qalqon ortida. */
    private boolean guardUp(ServerLevel lv, LivingEntity t) {
        if (!getOffhandItem().is(Items.SHIELD)) return false;
        boolean wait = getAttackStrengthScale(0.5f) < 0.75f && onGround();
        if (wait && !isUsingItem() && !getCooldowns().isOnCooldown(getOffhandItem())) gameMode.useItem(this, lv, getOffhandItem(), InteractionHand.OFF_HAND);
        if (!wait) stopUsingIfNeeded();
        return wait;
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
