package dev.visudo.client.army;

import dev.visudo.army.Kind;
import dev.visudo.army.OrderKind;
import dev.visudo.army.Role;
import dev.visudo.army.Stuck;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
    String label = "Kutmoqda";
    final Stuck stuck = new Stuck(50, 0.6);

    /** True once the unit has been told to play survival: it gets no starting kit and keeps its own goal (saved with the registry). */
    boolean survive;
    Survivor.State surv;
    /** What the unit carries and wears, as last seen (saved with the registry and given back when it rejoins). */
    com.google.gson.JsonObject bag;
    /** Set when the registry says the unit was playing survival when the world was saved: it carries on after it rejoins. */
    boolean resume;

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
