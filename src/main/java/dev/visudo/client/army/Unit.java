package dev.visudo.client.army;

import dev.visudo.army.Kind;
import dev.visudo.army.OrderKind;
import dev.visudo.army.Role;
import dev.visudo.army.Stuck;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** One unit of the army: its saved identity plus what it is doing now. Only the server thread touches it. */
final class Unit {
    final String id;
    final UUID uuid;
    final Role role;
    final String name;
    /** The player entity; null while the bot is not in the game (not joined yet, or just rejoining). */
    Bot bot;
    int deadTicks;
    int missingTicks;
    long lastLookup;
    double lastX, lastY, lastZ;
    ServerLevel lastLevel;
    boolean glow;

    OrderKind order = OrderKind.IDLE;
    double tx, ty, tz;
    double radius = 8;
    double homeX, homeY, homeZ;
    boolean hasHome;
    UUID attackTarget;
    UUID engaged;
    List<double[]> patrol = new ArrayList<>();
    int patrolIdx;
    int stuckEvents;
    long lastNav = -100;
    long lastScan;
    long noEngageUntil;
    BlockPos farmCell;
    /** Yo'lda ko'rib qolgan ruda. */
    BlockPos spare;
    long spareUntil, gleanAt;
    /** Ko'mir topilmadi: shu vaqtgacha o'choqqa yog'och yoqiladi. */
    long noCoalUntil;
    long farmScan;
    int farmTicks;
    Quartermaster.Trip trip;
    /** Hozir yasalayotgan jihoz va vaqtincha qoldirilganlari (qachongacha). */
    String tripFor = "";
    final java.util.Map<String, Long> postponed = new java.util.HashMap<>();
    /** Dunyoni kezish holati. */
    final Survivor.State wander = new Survivor.State(dev.visudo.army.Survival.Goal.AUTO);
    /** Kovlab va ko'prik qo'yib yurish (tabiiy dunyoda). */
    final Sight sight = new Sight();
    final Scout scout = new Scout();
    final Delver delver = new Delver(sight);
    final Care.State care = new Care.State();
    Runner.State run = new Runner.State();
    Surveyor.State survey = new Surveyor.State();
    /** Sandiqqa hali olib borilmagan ov soni. */
    int haul;
    String label = "Kutmoqda";
    final Stuck stuck = new Stuck(50, 0.6);

    /** True once the unit has been told to play survival: it gets no starting kit and keeps its own goal (saved with the registry). */
    boolean survive;
    Survivor.State surv;
    /** What the unit carries and wears, as last seen (saved with the registry and given back when it rejoins). */
    com.google.gson.JsonObject bag;
    /** Set when the registry says the unit was playing survival when the world was saved: it carries on after it rejoins. */
    boolean resume;
    /** Halok bo'lib qaytadan tug'ilgach davom ettiriladigan buyruq. */
    OrderKind reborn;

    int jobId;
    Kind jobKind;
    long jobUntil;
    Worker.Task work;

    Unit(String id, UUID uuid, Role role, String name) {
        this.id = id;
        this.uuid = uuid;
        this.role = role;
        this.name = name;
    }

    int number() {
        try {
            return Integer.parseInt(id);
        } catch (NumberFormatException e) {
            return id.hashCode();
        }
    }

    /** Switches to a new order and forgets everything about the old one. */
    void setOrder(OrderKind k) {
        order = k;
        engaged = null;
        attackTarget = null;
        stuckEvents = 0;
        stuck.reset();
        lastNav = -100;
        if (k != OrderKind.MINE && k != OrderKind.BUILD) work = null;
        trip = null;
        postponed.clear();
        delver.reset();
        scout.reset();
        farmCell = null;
        farmTicks = 0;
        haul = 0;
        if (bot != null && bot.fishing != null) bot.fishing.discard();
        if (bot != null) Wings.fold(bot);
        if (k != OrderKind.SURVIVE) resume = false;
        if (bot != null) {
            bot.setTarget(null);
            bot.getNavigation().stop();
        }
    }

    /** Stands still where it is, as its new home. */
    void idleHere() {
        setOrder(OrderKind.IDLE);
        if (bot != null) {
            homeX = bot.getX();
            homeY = bot.getY();
            homeZ = bot.getZ();
            hasHome = true;
        }
        label = OrderKind.IDLE.title;
    }
}
