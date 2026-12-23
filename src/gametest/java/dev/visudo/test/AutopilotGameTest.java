package dev.visudo.test;

import dev.visudo.client.modules.AutopilotModule;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The autopilot's special moves in a real world: a ladder, a door, a fence gate, a gap and water. */
@SuppressWarnings("UnstableApiUsage")
public class AutopilotGameTest implements FabricClientGameTest {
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
            int[] o = new int[3];
            context.runOnClient(client -> {
                o[0] = client.player.getBlockX();
                o[1] = client.player.getBlockY();
                o[2] = client.player.getBlockZ();
            });
            int x = o[0], y = o[1], z = o[2];
            srv.runCommand("difficulty peaceful");
            srv.runCommand("gamemode survival @a");
            String line = (x + 4) + " " + y + " " + (z - 12) + " " + (x + 4);
            List<String> failures = new ArrayList<>();

            List<String> ladder = new ArrayList<>();
            ladder.add("fill " + (x + 4) + " " + y + " " + (z - 12) + " " + (x + 7) + " " + (y + 3) + " " + (z + 12) + " minecraft:stone");
            for (int h = 0; h < 4; h++) ladder.add("setblock " + (x + 3) + " " + (y + h) + " " + z + " minecraft:ladder[facing=west]");
            scene(context, singleplayer, o, "ladder", ladder, x + 5, y + 4, z, failures);

            scene(context, singleplayer, o, "door", List.of(
                "fill " + line + " " + (y + 2) + " " + (z + 12) + " minecraft:stone",
                "setblock " + (x + 4) + " " + y + " " + z + " minecraft:oak_door[facing=east,half=lower]",
                "setblock " + (x + 4) + " " + (y + 1) + " " + z + " minecraft:oak_door[facing=east,half=upper]"), x + 8, y, z, failures);

            scene(context, singleplayer, o, "gate", List.of(
                "fill " + line + " " + y + " " + (z + 12) + " minecraft:oak_fence",
                "setblock " + (x + 4) + " " + y + " " + z + " minecraft:oak_fence_gate[facing=east]"), x + 8, y, z, failures);

            scene(context, singleplayer, o, "gap", List.of(
                "fill " + (x + 4) + " " + (y - 2) + " " + (z - 12) + " " + (x + 4) + " " + (y - 1) + " " + (z + 12) + " minecraft:air"),
                x + 8, y, z, failures);

            scene(context, singleplayer, o, "water", List.of(
                "fill " + (x + 3) + " " + (y - 2) + " " + (z - 12) + " " + (x + 7) + " " + (y - 1) + " " + (z + 12) + " minecraft:water"),
                x + 11, y, z, failures);

            if (!failures.isEmpty()) throw new AssertionError("autopilot moves failed: " + failures);
        }
    }

    private static void scene(ClientGameTestContext context, TestSingleplayerContext singleplayer, int[] o, String name,
                              List<String> build, int gx, int gy, int gz, List<String> failures) {
        var srv = singleplayer.getServer();
        int x = o[0], y = o[1], z = o[2];
        srv.runCommand("tp @a " + (x + 0.5) + " " + y + " " + (z + 0.5));
        srv.runCommand("fill " + (x - 2) + " " + y + " " + (z - 14) + " " + (x + 14) + " " + (y + 7) + " " + (z + 14) + " minecraft:air");
        srv.runCommand("fill " + (x - 2) + " " + (y - 2) + " " + (z - 14) + " " + (x + 14) + " " + (y - 1) + " " + (z + 14) + " minecraft:stone");
        for (String command : build) srv.runCommand(command);
        context.waitTicks(30);
        context.runOnClient(client -> {
            if (!AutopilotModule.goTo(gx, gy, gz)) throw new AssertionError("autopilot did not start");
        });
        double[] low = {y};
        for (int i = 0; i < 160; i++) { // up to 800 ticks
            context.waitTicks(5);
            boolean[] running = {true};
            context.runOnClient(client -> {
                running[0] = AutopilotModule.active();
                low[0] = Math.min(low[0], client.player.getY());
            });
            if (!running[0]) break;
        }
        context.takeScreenshot("30-move-" + name);
        context.runOnClient(client -> {
            String out = AutopilotModule.lastOutcome();
            String where = client.player.getX() + " " + client.player.getY() + " " + client.player.getZ();
            System.out.println("VISUDO-MOVE " + name + " outcome=" + out + " at=" + where + " goal=" + gx + " " + gy + " " + gz + " lowest=" + low[0]);
            if (!out.equals("arrived")) failures.add(name + ": " + out + " at " + where);
            if (name.equals("gap") && low[0] < y - 0.5) failures.add("gap: fell into the trench");
            AutopilotModule.stop();
        });
    }
}
