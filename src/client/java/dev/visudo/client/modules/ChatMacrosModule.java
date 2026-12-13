package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Macros;
import dev.visudo.core.Module;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Sends a saved chat line or command when its key is pressed. Macros are made with /visudo macro add. Keys only work
 * while no screen is open, so typing in chat never triggers one. A line is sent exactly as you would type it.
 */
public final class ChatMacrosModule extends Module {
    private final IntSetting cooldown = add(new IntSetting("cooldown", "Ikki yuborish orasidagi eng kam tik (20 tik = 1 soniya).", 10, 0, 200));
    private final Map<String, Boolean> down = new HashMap<>();
    private int wait;

    public ChatMacrosModule() {
        super("chat-macros", "Saqlangan xabar yoki buyruqni tugma bosilganda yuboradi (/visudo macro).", Category.MISC);
    }

    @Override
    protected void onEnable() {
        down.clear();
        wait = 0;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getWindow() == null) return;
        if (wait > 0) wait--;
        boolean canAct = mc.screen == null && mc.player != null;
        for (Macros.Macro m : Macros.shared().all()) {
            if (m.key() < 0) {
                down.remove(m.name());
                continue;
            }
            boolean now = GLFW.glfwGetKey(mc.getWindow().handle(), m.key()) == GLFW.GLFW_PRESS;
            boolean was = down.getOrDefault(m.name(), false);
            down.put(m.name(), now);
            if (now && !was && canAct && wait <= 0) {
                send(m.text());
                wait = cooldown.get();
            }
        }
    }

    /** Sends the macro with this name now. False if there is no such macro or no world. */
    public static boolean run(String name) {
        Macros.Macro m = Macros.shared().get(name);
        if (m == null || Minecraft.getInstance().player == null) return false;
        send(m.text());
        return true;
    }

    private static void send(String text) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        String t = text.trim();
        if (t.startsWith("/")) p.connection.sendCommand(t.substring(1));
        else p.connection.sendChat(t);
    }
}
