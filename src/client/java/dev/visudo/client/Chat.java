package dev.visudo.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Messages to the player's own chat window. Never sent to a server. */
public final class Chat {
    private static final int VIOLET = 0x7468FF;

    private Chat() {
    }

    public static void info(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Component prefix = Component.literal("[visudo] ").withStyle(s -> s.withColor(VIOLET));
        mc.player.displayClientMessage(prefix.copy().append(Component.literal(text)), false);
    }
}
