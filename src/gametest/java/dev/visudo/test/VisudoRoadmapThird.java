package dev.visudo.test;

import dev.visudo.client.modules.AutoTrapModule;
import dev.visudo.client.modules.CombatAdvisorModule;
import dev.visudo.client.modules.CrystalSolverModule;
import dev.visudo.client.modules.NetJitterModule;
import dev.visudo.client.modules.SurvivalOracleModule;
import dev.visudo.client.modules.ThreatMatrixModule;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.level.block.Blocks;

/** crystal-solver, auto-trap and threat-matrix against the real game. */
@SuppressWarnings("UnstableApiUsage")
final class VisudoRoadmapThird {
    private static final int X = 9000, Y = 120, Z = 9000;

    private VisudoRoadmapThird() {
    }

    static void run(ClientGameTestContext context, Consumer<String> server) {
        server.accept("forceload add " + (X - 32) + " " + (Z - 32) + " " + (X + 32) + " " + (Z + 32));
        // the pearl test leaves the player with one heart: build the stage in creative, then heal
        server.accept("gamemode creative @a");
        server.accept("tp @a " + (X + 0.5) + " " + (Y + 2) + " " + (Z + 0.5));
        context.waitTicks(20);
        server.accept("difficulty normal");
        server.accept("gamerule spawn_mobs false");
        server.accept("time set noon");
        server.accept("fill " + (X - 20) + " " + (Y - 1) + " " + (Z - 20) + " " + (X + 20) + " " + (Y - 1) + " " + (Z + 20) + " minecraft:stone");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 20");
        server.accept("clear @a");
        context.waitTicks(100);
        server.accept("gamemode survival @a");
        solver(context, server);
        trap(context, server);
        threat(context, server);
        advisor(context, server);
        survival(context, server);
    }

    private static Module module(String name) {
        Module m = Modules.get(name);
        if (m == null) throw new AssertionError("module is not registered: " + name);
        return m;
    }

    private static void reset(ClientGameTestContext context, Consumer<String> server) {
        server.accept("kill @e[type=!minecraft:player]");
        server.accept("fill " + (X - 8) + " " + Y + " " + (Z - 8) + " " + (X + 8) + " " + (Y + 5) + " " + (Z + 8) + " minecraft:air");
        server.accept("fill " + (X - 20) + " " + (Y - 1) + " " + (Z - 20) + " " + (X + 20) + " " + (Y - 1) + " " + (Z + 20) + " minecraft:stone");
        server.accept("clear @a");
        server.accept("effect clear @a");
        server.accept("effect give @a minecraft:instant_health 1 5");
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z + 0.5) + " 0 20");
        context.waitTicks(30);
    }

    private static float huskHealth(net.minecraft.client.Minecraft client) {
        for (var e : client.level.entitiesForRendering()) {
            if (e instanceof Husk h) return h.isAlive() ? h.getHealth() : 0;
        }
        return 0;
    }

    private static void solver(ClientGameTestContext context, Consumer<String> server) {
        reset(context, server);
        // a husk behind a wool wall, one obsidian on the near side: the first blast has to open the wall
        server.accept("tp @a " + (X + 0.5) + " " + Y + " " + (Z - 0.5) + " 0 20"); // four blocks from the blast
        server.accept("setblock " + X + " " + (Y - 1) + " " + (Z + 3) + " minecraft:obsidian");
        server.accept("fill " + (X - 2) + " " + Y + " " + (Z + 4) + " " + (X + 2) + " " + (Y + 2) + " " + (Z + 4) + " minecraft:white_wool");
        server.accept("summon minecraft:husk " + (X + 0.5) + " " + Y + " " + (Z + 5.5) + " {NoAI:1b,PersistenceRequired:1b}");
        server.accept("item replace entity @a hotbar.0 with minecraft:end_crystal 8");
        for (String slot : new String[] {"head", "chest", "legs", "feet"}) {
            String item = slot.equals("head") ? "helmet" : slot.equals("chest") ? "chestplate" : slot.equals("legs") ? "leggings" : "boots";
            server.accept("item replace entity @a armor." + slot + " with minecraft:netherite_" + item + "[minecraft:enchantments={\"minecraft:blast_protection\":4}]");
        }
        context.waitTicks(30);
        context.runOnClient(client -> Modules.setEnabled(module("crystal-solver"), true));
        context.waitTicks(20);
        context.takeScreenshot("47-crystal-solver");
        float[] before = new float[2];
        double[] predicted = new double[2];
        context.runOnClient(client -> {
            var plan = ((CrystalSolverModule) module("crystal-solver")).plan();
            before[0] = huskHealth(client);
            before[1] = client.player.getHealth();
            predicted[0] = plan.target();
            predicted[1] = plan.self();
            System.out.println("VISUDO-ROAD solver plan=" + plan + " husk=" + before[0] + " self=" + before[1]);
            if (plan.steps().size() < 2) throw new AssertionError("a chain was expected, got " + plan);
            CrystalSolverModule m = (CrystalSolverModule) module("crystal-solver");
            m.settings().stream().filter(s -> s.name.equals("execute")).forEach(s -> ((dev.visudo.core.BoolSetting) s).set(true));
        });
        context.waitFor(client -> ((CrystalSolverModule) module("crystal-solver")).completed() > 0, 300);
        context.waitTicks(10);
        context.runOnClient(client -> {
            float husk = huskHealth(client), self = client.player.getHealth();
            double dealt = before[0] - husk, taken = before[1] - self;
            System.out.println("VISUDO-ROAD solver dealt=" + dealt + " predicted>=" + predicted[0] + " taken=" + taken + " predicted<=" + predicted[1]
                + " wall=" + client.level.getBlockState(new BlockPos(X, Y, Z + 4)));
            // natural regeneration can only lower "taken"
            if (dealt < predicted[0] - 1.0) throw new AssertionError("less damage than the lower bound: " + dealt + " < " + predicted[0]);
            if (!client.player.isAlive()) throw new AssertionError("the chain killed its owner");
            if (taken < predicted[1] * 0.5 - 1.0) throw new AssertionError("the self damage estimate is far off: " + taken);
            if (taken > predicted[1] + 1.0) throw new AssertionError("more self damage than the upper bound: " + taken);
            if (!client.level.getBlockState(new BlockPos(X, Y, Z + 4)).isAir()) throw new AssertionError("the wall is still there");
            CrystalSolverModule m = (CrystalSolverModule) module("crystal-solver");
            m.settings().stream().filter(s -> s.name.equals("execute")).forEach(s -> ((dev.visudo.core.BoolSetting) s).set(false));
            Modules.setEnabled(m, false);
        });
    }

    private static void trapStage(ClientGameTestContext context, Consumer<String> server) {
        reset(context, server);
        server.accept("summon minecraft:husk " + (X + 0.5) + " " + Y + " " + (Z + 3.5) + " {NoAI:1b,PersistenceRequired:1b}");
        server.accept("item replace entity @a hotbar.0 with minecraft:cobweb 4");
        server.accept("item replace entity @a hotbar.1 with minecraft:sand 4");
        // a pillar beside the husk gives the falling block something to be clicked on
        server.accept("fill " + (X + 1) + " " + Y + " " + (Z + 3) + " " + (X + 1) + " " + (Y + 2) + " " + (Z + 3) + " minecraft:stone");
        context.waitTicks(20);
    }

    private static void set(String module, String setting, boolean value) {
        module(module).settings().stream().filter(s -> s.name.equals(setting)).forEach(s -> ((dev.visudo.core.BoolSetting) s).set(value));
    }

    private static void trap(ClientGameTestContext context, Consumer<String> server) {
        trapStage(context, server);
        context.runOnClient(client -> {
            set("auto-trap", "hostile", true);
            Modules.setEnabled(module("auto-trap"), true);
        });
        context.waitTicks(60);
        context.takeScreenshot("48-auto-trap");
        context.runOnClient(client -> {
            AutoTrapModule m = (AutoTrapModule) module("auto-trap");
            var feet = client.level.getBlockState(new BlockPos(X, Y, Z + 3));
            int sand = client.player.getInventory().getItem(1).getCount();
            System.out.println("VISUDO-ROAD trap web placed=" + m.placed() + " feet=" + feet + " sand left=" + sand);
            if (!feet.is(Blocks.COBWEB) || m.placed() != 1 || sand != 4) throw new AssertionError("expected one web and no wasted sand");
            Modules.setEnabled(m, false);
        });
        trapStage(context, server);
        context.runOnClient(client -> {
            set("auto-trap", "web", false);
            Modules.setEnabled(module("auto-trap"), true);
        });
        context.waitTicks(80);
        context.runOnClient(client -> {
            var head = client.level.getBlockState(new BlockPos(X, Y + 1, Z + 3));
            int sand = client.player.getInventory().getItem(1).getCount();
            System.out.println("VISUDO-ROAD trap sand head=" + head + " sand left=" + sand);
            if (!head.is(Blocks.SAND)) throw new AssertionError("the husk was not buried: " + head);
            Modules.setEnabled(module("auto-trap"), false);
            set("auto-trap", "web", true);
            set("auto-trap", "hostile", false);
        });
    }

    private static void threat(ClientGameTestContext context, Consumer<String> server) {
        reset(context, server);
        server.accept("summon minecraft:husk " + (X + 0.5) + " " + Y + " " + (Z + 4.5) + " {NoAI:1b,PersistenceRequired:1b,equipment:{mainhand:{id:\"minecraft:netherite_sword\",count:1}}}");
        server.accept("summon minecraft:zombie " + (X + 0.5) + " " + Y + " " + (Z - 3.5) + " {NoAI:1b,PersistenceRequired:1b}");
        context.waitTicks(20);
        context.runOnClient(client -> Modules.setEnabled(module("threat-matrix"), true));
        context.waitTicks(20);
        context.takeScreenshot("49-threat-matrix");
        context.runOnClient(client -> {
            ThreatMatrixModule m = (ThreatMatrixModule) module("threat-matrix");
            var top = m.ranked().isEmpty() ? null : (LivingEntity) client.level.getEntity(m.ranked().get(0).foe().id());
            System.out.println("VISUDO-ROAD threat ranked=" + m.ranked() + " sandwiched=" + m.sandwiched() + " escape=" + m.escape());
            if (m.ranked().size() != 2 || !(top instanceof Husk)) throw new AssertionError("the armed husk must be first");
            if (!m.sandwiched() || m.escape() == null || Math.abs(m.escape().x() - client.player.getX()) < 4) throw new AssertionError("expected a way out to the side");
            Modules.setEnabled(m, false);
        });
        server.accept("kill @e[type=!minecraft:player]");
    }

    private static void advisor(ClientGameTestContext context, Consumer<String> server) {
        reset(context, server);
        server.accept("summon minecraft:husk " + (X + 0.5) + " " + Y + " " + (Z + 12.5) + " {NoAI:1b,PersistenceRequired:1b}");
        context.waitTicks(20);
        context.runOnClient(client -> {
            Modules.setEnabled(module("combat-advisor"), true);
            Modules.setEnabled(module("net-jitter"), true);
        });
        context.waitTicks(60);
        context.takeScreenshot("50-combat-advisor");
        context.runOnClient(client -> {
            CombatAdvisorModule a = (CombatAdvisorModule) module("combat-advisor");
            NetJitterModule n = (NetJitterModule) module("net-jitter");
            System.out.println("VISUDO-ROAD advisor mode=" + (a.advice() == null ? null : a.advice().mode()) + " reason=" + (a.advice() == null ? null : a.advice().reason())
                + " ping samples=" + n.jitter().samples() + " mean=" + n.jitter().mean());
            if (a.advice() == null || a.advice().mode() != dev.visudo.core.combat.CombatAdvice.Mode.HOLD) throw new AssertionError("a far husk should give HOLD: " + a.advice());
            if (n.jitter().samples() < 1) throw new AssertionError("no ping samples were taken");
            Modules.setEnabled(a, false);
            Modules.setEnabled(n, false);
        });
        server.accept("kill @e[type=!minecraft:player]");
    }

    private static void survival(ClientGameTestContext context, Consumer<String> server) {
        reset(context, server);
        server.accept("item replace entity @a hotbar.0 with minecraft:bread 4");
        context.waitTicks(20);
        context.runOnClient(client -> {
            client.player.getFoodData().setFoodLevel(3);
            Modules.setEnabled(module("survival-oracle"), true);
        });
        context.waitTicks(40);
        context.takeScreenshot("51-survival-oracle");
        context.runOnClient(client -> {
            SurvivalOracleModule m = (SurvivalOracleModule) module("survival-oracle");
            var r = m.result();
            System.out.println("VISUDO-ROAD survival best=" + (r == null ? null : r.best()) + " value=" + (r == null ? null : r.value()));
            if (r == null || r.best() != dev.visudo.core.survival.SurvivalOracle.Action.EAT) throw new AssertionError("hungry with bread should eat: " + r);
            Modules.setEnabled(m, false);
        });
        server.accept("clear @a");
    }
}
