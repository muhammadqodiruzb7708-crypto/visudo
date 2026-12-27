package dev.visudo.client;

import dev.visudo.core.Notices;

/** Messages to the player. Shown as notices in the top-right corner, not in chat. Never sent to a server. */
public final class Chat {
    private Chat() {
    }

    public static void info(String text) {
        Notices.add(text, false);
    }

    public static void error(String text) {
        Notices.add(text, true);
    }
}
