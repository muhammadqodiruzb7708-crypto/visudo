package dev.visudo.test;

import dev.visudo.client.modules.JitterCompensatorModule;
import dev.visudo.client.modules.PhysicsTwinModule;
import dev.visudo.client.modules.PortalRouterModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.TickRate;
import dev.visudo.core.route.Portal;
import dev.visudo.core.sim.Body;
import dev.visudo.core.sim.MoveInput;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.level.Level;

/** physics-twin, tps-sync and portal-router against the real game: its movement, its tick rate, its portals. */
@SuppressWarnings("UnstableApiUsage")
public final class VisudoRoadmapGameTest implements FabricClientGameTest {
    private static final int X = 5000, Y = 120, Z = 5000;

    @Override
    public void runTest(ClientGameTestContext context) {
        context.runOnClient(client -> {
            client.options.framerateLimit().set(30);
            client.options.renderDistance().set(5);
        });
        context.waitTicks(5);
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getClientWorld().waitForChunksRender();
            var srv = singleplayer.getServer();
            physics(context, s -> srv.runCommand(s));
            tickRate(context, s -> srv.runCommand(s));
            portals(context, s -> srv.runCommand(s));
            VisudoRoadmapSecond.run(context, s -> srv.runCommand(s));
            VisudoRoadmapThird.run(context, s -> srv.runCommand(s));
            VisudoRoadmapPixel.run(context, s -> srv.runCommand(s));
        }
    }

    private static <T extends Module> T on(String name, Class<T> type) {
        Module m = Modules.get(name);
        if (m == null) throw new AssertionError("module is not registered: " + name);
        if (!Modules.setEnabled(m, true)) throw new AssertionError("module did not turn on: " + name);
        return type.cast(m);
    }

    private static void off(String name) {
        Module m = Modules.get(name);
        if (!m.isEnabled()) throw new AssertionError("module turned itself off (it kept failing): " + name);
        Modules.setEnabled(m, false);
    }

    /**
     * Predicts {@code ticks} ahead from the state of one tick, lets the game run, and compares. The key (when given) is
     * already held, so the input the twin assumes is the one the game really uses.
     */
    private static void compare(ClientGameTestContext context, String what, double forward, boolean jump, boolean sprint, int ticks) {
        double[] predicted = new double[3];
        context.runOnClient(client -> {
            PhysicsTwinModule twin = (PhysicsTwinModule) Modules.get("physics-twin");
            var p = client.player;
            Body b = twin.simulate(p, client.level, new MoveInput(0, forward, jump, sprint, p.getYRot()), ticks);
            if (b == null) throw new AssertionError("the twin gave up: " + what);
            predicted[0] = b.x;
            predicted[1] = b.y;
            predicted[2] = b.z;
        });
        context.waitTicks(ticks);
        context.runOnClient(client -> {
            var p = client.player;
            double error = Math.sqrt(Math.pow(p.getX() - predicted[0], 2) + Math.pow(p.getY() - predicted[1], 2) + Math.pow(p.getZ() - predicted[2], 2));
            System.out.println("VISUDO-ROAD physics " + what + " ticks=" + ticks + " error=" + error);
            if (error > 0.05) throw new AssertionError(what + ": prediction is off by " + error + " blocks, game " + p.position()
                + " twin " + predicted[0] + " " + predicted[1] + " " + predicted[2]);
        });
    }

    private static void physics(ClientGameTestContext context, Consumer<String> server) {
        server.accept("gamemode survival @a");
        server.accept("difficulty peaceful");
        server.accept("forceload add " + (X - 8) + " " + (Z - 8) + " " + (X + 8) + " " + (Z + 40));
        server.accept("fill " + (X - 4) + " " + (Y - 1) + " " + (Z - 4) + " " + (X + 4) + " " + (Y - 1) + " " + (Z + 40) + " minecraft:stone");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 25");
        context.waitTicks(100);
        context.runOnClient(client -> on("physics-twin", PhysicsTwinModule.class));

        context.getInput().holdKey(options -> options.keyUp);
        context.waitTicks(15);
        compare(context, "walking", 0.98, false, false, 20);
        context.takeScreenshot("39-physics-twin-walking");
        context.runOnClient(client -> {
            double shown = ((PhysicsTwinModule) Modules.get("physics-twin")).error();
            if (shown < 0 || shown > 0.05) throw new AssertionError("the card shows a wrong accuracy: " + shown);
        });
        context.getInput().holdKey(options -> options.keyJump);
        context.waitTicks(25);
        compare(context, "jumping", 0.98, true, false, 20);
        context.getInput().releaseKey(options -> options.keyJump);
        context.getInput().releaseKey(options -> options.keyUp);
        context.waitTicks(20);

        // a slab to step up and a block to stop at
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 25");
        server.accept("fill " + (X - 1) + " " + Y + " " + (Z + 3) + " " + (X + 1) + " " + Y + " " + (Z + 3) + " minecraft:stone_slab");
        server.accept("fill " + (X - 1) + " " + Y + " " + (Z + 6) + " " + (X + 1) + " " + (Y + 1) + " " + (Z + 6) + " minecraft:stone");
        context.waitTicks(20);
        context.getInput().holdKey(options -> options.keyUp);
        context.waitTicks(3);
        compare(context, "slab-and-wall", 0.98, false, false, 40);
        context.getInput().releaseKey(options -> options.keyUp);
        server.accept("fill " + (X - 1) + " " + Y + " " + (Z + 3) + " " + (X + 1) + " " + (Y + 1) + " " + (Z + 6) + " minecraft:air");
        context.waitTicks(20);

        // a fall: landing time and damage must match what the game does
        server.accept("effect give @a minecraft:instant_health 1 5");
        context.waitTicks(20);
        // 12.5 blocks, not 12: right after a teleport the server does not count the first 0.08 of the fall, which would
        // change the damage of a fall that ends exactly on a whole number
        server.accept("tp @a " + (X + 0.5) + " " + (Y + 12.5) + " " + (Z + 0.5) + " 0 60");
        context.waitTicks(4);
        float[] health = new float[1];
        int[] predicted = new int[2];
        context.runOnClient(client -> {
            PhysicsTwinModule twin = (PhysicsTwinModule) Modules.get("physics-twin");
            health[0] = client.player.getHealth();
            predicted[0] = twin.damage();
            predicted[1] = twin.landingAt();
        });
        context.runOnClient(client -> {
            double shown = ((PhysicsTwinModule) Modules.get("physics-twin")).error();
            if (shown > 0.05) throw new AssertionError("a teleport counted as a prediction error: " + shown);
        });
        context.takeScreenshot("40-physics-twin-fall");
        // health comes back by itself on peaceful, so the lowest value seen is the one right after the hit
        float[] lowest = {health[0]};
        for (int i = 0; i < predicted[1] + 8; i++) {
            context.waitTick();
            context.runOnClient(client -> lowest[0] = Math.min(lowest[0], client.player.getHealth()));
        }
        context.runOnClient(client -> {
            float lost = health[0] - lowest[0];
            System.out.println("VISUDO-ROAD fall predicted damage=" + predicted[0] + " landing=" + predicted[1] + " real=" + lost);
            if (predicted[1] <= 0 || Math.abs(lost - predicted[0]) > 0.01 || !client.player.onGround())
                throw new AssertionError("fall prediction wrong: damage " + predicted[0] + " vs " + lost + ", landing " + predicted[1]);
            off("physics-twin");
        });
    }

    private static void tickRate(ClientGameTestContext context, Consumer<String> server) {
        context.runOnClient(client -> on("tps-sync", JitterCompensatorModule.class));
        server.accept("tick rate 10");
        context.waitTicks(200);
        context.takeScreenshot("41-tps");
        context.runOnClient(client -> {
            TickRate r = TickRate.shared();
            System.out.println("VISUDO-ROAD tps=" + r.tps() + " samples=" + r.samples() + " scale10=" + r.scale(10));
            if (r.samples() < 3 || Math.abs(r.tps() - 10) > 1.5) throw new AssertionError("expected about 10 TPS: " + r.tps());
            if (r.scale(10) < 17) throw new AssertionError("timers were not stretched: " + r.scale(10));
            off("tps-sync");
            if (r.scale(10) != 10) throw new AssertionError("timers stay stretched after the module is off");
        });
        server.accept("tick rate 20");
        context.waitTicks(20);
    }

    private static void portals(ClientGameTestContext context, Consumer<String> server) {
        context.runOnClient(client -> {
            PortalRouterModule r = on("portal-router", PortalRouterModule.class);
            r.target(false, X + 8000, Z);
        });
        context.waitTicks(30);
        context.runOnClient(client -> {
            var route = ((PortalRouterModule) Modules.get("portal-router")).route();
            if (route == null || route.steps().size() != 1) throw new AssertionError("without obsidian the only way is to walk: " + route);
        });
        server.accept("give @a minecraft:obsidian 20");
        context.waitTicks(40);
        context.takeScreenshot("42-route");
        context.runOnClient(client -> {
            var route = ((PortalRouterModule) Modules.get("portal-router")).route();
            System.out.println("VISUDO-ROAD route " + route);
            if (route == null || route.obsidian() != 20) throw new AssertionError("expected a route through two new portals: " + route);
        });

        // walk into a real portal: creative players cross at once, and both ends must be remembered
        server.accept("gamemode creative @a");
        server.accept("fill " + (X + 3) + " " + (Y - 1) + " " + Z + " " + (X + 6) + " " + (Y + 3) + " " + Z + " minecraft:obsidian");
        server.accept("fill " + (X + 4) + " " + Y + " " + Z + " " + (X + 5) + " " + (Y + 2) + " " + Z + " minecraft:nether_portal[axis=x]");
        context.waitTicks(10);
        server.accept("tp @a " + (X + 4.5) + " " + Y + " " + (Z + 0.5));
        context.waitFor(client -> client.level != null && client.level.dimension() == Level.NETHER, 400);
        context.waitFor(client -> PortalRouterModule.book().all().size() >= 2, 400);
        context.runOnClient(client -> {
            var all = PortalRouterModule.book().all();
            System.out.println("VISUDO-ROAD portals " + all);
            Portal out = all.stream().filter(p -> !p.nether()).findFirst().orElseThrow();
            Portal in = all.stream().filter(Portal::nether).findFirst().orElseThrow();
            if (Math.abs(out.x() - (X + 4)) > 2 || Math.abs(in.x() - out.x() / 8) > 20) throw new AssertionError("wrong portals: " + all);
            off("portal-router");
        });
    }
}
