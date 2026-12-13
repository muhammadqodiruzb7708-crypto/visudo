package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.menu.ClientModel;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Shows how much time each switched-on module takes per game tick (a tick has 50 ms), slowest first. */
public final class ProfilerModule extends Module {
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.TOP_RIGHT, Corners.ALL));

    public ProfilerModule() {
        super("profiler", "Qaysi modul qancha vaqt olayotganini ko'rsatadi (/visudo profile ham bor).", Category.MISC);
    }

    public String corner() {
        return corner.get();
    }

    private static List<Module> busiest() {
        List<Module> list = new ArrayList<>();
        for (Module m : Modules.all()) if (m.isEnabled() && !(m instanceof ProfilerModule)) list.add(m);
        list.sort(Comparator.comparingDouble(Module::avgTickMillis).reversed());
        return list;
    }

    private static int color(double ms) {
        return ms >= 2.0 ? 0xFFFF7B7B : ms >= 0.5 ? 0xFFFFD84A : 0;
    }

    /** The rows of the HUD card: the five slowest modules and the total. */
    public List<HudCard.Row> rows() {
        List<Module> list = busiest();
        List<HudCard.Row> rows = new ArrayList<>();
        double total = 0;
        for (Module m : list) total += m.avgTickMillis();
        for (int i = 0; i < Math.min(5, list.size()); i++) {
            Module m = list.get(i);
            rows.add(new HudCard.Row(ClientModel.pretty(m.name), String.format("%.2f ms", m.avgTickMillis()), color(m.avgTickMillis())));
        }
        if (rows.isEmpty()) rows.add(new HudCard.Row("Modullar", "yoqilmagan", 0));
        else rows.add(new HudCard.Row("Jami", String.format("%.2f ms", total), color(total)));
        return rows;
    }

    /** Lines for /visudo profile: every switched-on module with its time per tick. */
    public static List<String> report() {
        List<String> lines = new ArrayList<>();
        double total = 0;
        for (Module m : busiest()) {
            lines.add(String.format("%s: %.3f ms", m.name, m.avgTickMillis()));
            total += m.avgTickMillis();
        }
        if (lines.isEmpty()) lines.add("yoqilgan modul yo'q");
        else lines.add(String.format("jami: %.3f ms (bir tik = 50 ms)", total));
        return lines;
    }
}
