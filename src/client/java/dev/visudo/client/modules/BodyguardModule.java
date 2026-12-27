package dev.visudo.client.modules;

import com.google.gson.JsonObject;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;

/** Doimiy tansoqchilar: yoqilgan paytda askar va o'qchilar egasining yonida yurib, unga xavf solgan moblarni uradi. */
public final class BodyguardModule extends Module implements CardModule {
    private final IntSetting soldiers = add(new IntSetting("askarlar", "Doim yoningizda turadigan askarlar soni.", 2, 0, 16));
    private final IntSetting archers = add(new IntSetting("o'qchilar", "Doim yoningizda turadigan o'qchilar soni.", 1, 0, 16));
    private final IntSetting radius = add(new IntSetting("masofa", "Shuncha blok ichidagi yovuz moblar uriladi. Sizga hujum qilayotgani har doim.", 16, 6, 32));
    private String sent = "";

    public BodyguardModule() {
        super("bodyguard", "Tansoqchilar: botlar doim yoningizda, moblardan himoya qiladi. Halok bo'lgani o'rniga yangisi keladi.", Category.AUTOPILOT);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    private void send(boolean on) {
        JsonObject o = ArmyView.cmd("squad");
        o.addProperty("on", on);
        o.addProperty("soldiers", soldiers.get());
        o.addProperty("archers", archers.get());
        o.addProperty("radius", radius.get());
        ArmyView.send(o);
    }

    @Override
    protected void onEnable() {
        sent = "";
        ArmyView.need();
    }

    @Override
    protected void onTick() {
        if (!ClientArmy.active()) return;
        String now = soldiers.get() + " " + archers.get() + " " + radius.get();
        if (now.equals(sent)) return;
        sent = now;
        send(true);
    }

    @Override
    protected void onDisable() {
        if (ClientArmy.active()) send(false);
    }

    @Override
    public String corner() {
        return dev.visudo.core.Corners.BOTTOM_LEFT;
    }

    @Override
    public String title() {
        return "Tansoqchilar";
    }

    @Override
    public List<HudCard.Row> rows() {
        List<HudCard.Row> out = new ArrayList<>();
        for (ArmyView.UnitRow u : ArmyView.units()) {
            if (u.role().equals("worker") || out.size() >= 6) continue;
            out.add(new HudCard.Row(u.shown(), u.hp() + "/" + u.max(), u.hp() * 3 < u.max() ? 0xFFFF7A7A : 0));
        }
        return out;
    }
}
