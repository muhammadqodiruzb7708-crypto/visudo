package dev.visudo.client.modules;

import com.google.gson.JsonObject;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ListSetting;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Tanadan tanaga o'tish. Yoqilganda tanlangan botga kirasiz, chap va o'ng ko'rsatkich tugmalari keyingi botga o'tkazadi,
 * o'chirilganda o'z tanangizga qaytasiz. Bot tanasida o'yin odatdagidek: inventar, jang, qurilish, elitra, baliq ovi.
 */
public final class BodySwapModule extends Module implements CardModule {
    private final ListSetting unit = add(new ListSetting("bot", "Qaysi botning tanasiga kirasiz.", "bot yo'q", () -> ArmyView.units().stream().map(ArmyView.UnitRow::shown).toList()));
    private boolean left, right;

    public BodySwapModule() {
        super("body-swap", "Botning ichiga kirib o'ynaysiz: yoqsangiz kirasiz, o'chirsangiz qaytasiz, chap/o'ng tugma keyingi botga o'tkazadi.", Category.AUTOPILOT);
        add(new ActionSetting("shu-botga-kirish", "Tanlangan botning tanasiga o'tadi.", () -> {
            if (isEnabled()) enter();
            else dev.visudo.core.Modules.setEnabled(this, true);
        }));
        add(new ActionSetting("keyingi-bot", "Navbatdagi botning tanasiga sakraydi.", () -> go("next")));
        add(new ActionSetting("o'z-tanamga-qaytish", "O'z tanangiz va narsalaringizga qaytasiz.", () -> {
            if (isEnabled()) dev.visudo.core.Modules.setEnabled(this, false);
            else go("back");
        }));
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    private static void go(String to) {
        JsonObject o = ArmyView.cmd("swap");
        o.addProperty("unit", to);
        ArmyView.send(o);
    }

    private void enter() {
        String v = unit.get();
        if (v.isEmpty()) throw new IllegalStateException("Avval bot yarating (army moduli)");
        go(v.substring(0, v.indexOf('.')));
    }

    @Override
    protected void onEnable() {
        enter();
    }

    @Override
    protected void onDisable() {
        if (ClientArmy.active() && !ArmyView.body().isEmpty()) go("back");
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        boolean free = mc.screen == null;
        boolean l = free && GLFW.glfwGetKey(mc.getWindow().handle(), GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS;
        boolean r = free && GLFW.glfwGetKey(mc.getWindow().handle(), GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS;
        if (l && !left) go("prev");
        if (r && !right) go("next");
        left = l;
        right = r;
    }

    @Override
    public String corner() {
        return dev.visudo.core.Corners.TOP_LEFT;
    }

    @Override
    public String title() {
        return "Bot tanasida";
    }

    @Override
    public List<HudCard.Row> rows() {
        String body = ArmyView.body();
        return body.isEmpty() ? List.of() : List.of(new HudCard.Row("Bot", body, 0xFFFFD34D), new HudCard.Row("Almashish", "chap / o'ng tugma", 0));
    }
}
