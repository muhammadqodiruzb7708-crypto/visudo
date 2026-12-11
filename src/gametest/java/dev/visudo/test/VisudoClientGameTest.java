package dev.visudo.test;

import dev.visudo.client.gui.MenuScreen;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Starts a real client, opens a singleplayer world and switches a module on and off. */
@SuppressWarnings("UnstableApiUsage")
public class VisudoClientGameTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
            singleplayer.getClientWorld().waitForChunksRender();
            context.takeScreenshot("01-world");

            boolean[] on = {false};
            context.runOnClient(client -> {
                Module m = Modules.get("sprint");
                if (m == null) throw new AssertionError("sprint module is not registered");
                on[0] = Modules.setEnabled(m, true);
            });
            if (!on[0]) throw new AssertionError("sprint did not turn on");

            context.waitTicks(20);
            context.runOnClient(client -> {
                Module m = Modules.get("sprint");
                if (!m.isEnabled()) throw new AssertionError("sprint turned itself off");
                Modules.setEnabled(m, false);
            });
            context.takeScreenshot("02-after-toggle");

            context.runOnClient(client -> client.setScreen(new MenuScreen()));
            context.waitTicks(10);
            context.takeScreenshot("03-menu");
            context.runOnClient(client -> client.setScreen(null));
        }
    }
}
