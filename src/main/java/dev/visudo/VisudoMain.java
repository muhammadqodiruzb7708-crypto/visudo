package dev.visudo;

import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.army.ArmyNet;
import dev.visudo.client.army.ArmyServerCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

/**
 * The part of visudo that lives where the world lives: the army (units that play as ordinary players), the packets the
 * client uses to drive it, and the /army commands. It runs in singleplayer, on a LAN host and on a dedicated server
 * (for example a hosted Fabric server), so the same jar goes into the server's mods folder and into the client.
 */
public final class VisudoMain implements ModInitializer {
    @Override
    public void onInitialize() {
        ArmyHub.install();
        ArmyNet.register();
        CommandRegistrationCallback.EVENT.register(ArmyServerCommands::register);
    }
}
