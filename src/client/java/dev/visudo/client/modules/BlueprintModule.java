package dev.visudo.client.modules;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.visudo.client.Chat;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.army.Blueprints;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.ListSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Saqlangan uyni istalgan joyga qo'yib ko'radi va botlarga qurdiradi. Sariq qirra - chizmaning old (janubiy) tomoni. */
public final class BlueprintModule extends Module implements BoxModule, CardModule {
    private static final List<String> TURNS = List.of("0", "90", "180", "270");

    private final ListSetting file = add(new ListSetting("chizma", "visudo/schematics papkasidagi uylar va tayyor fermalar.", "papka bo'sh", Blueprints::list));
    private final ChoiceSetting turn = add(new ChoiceSetting("burish", "Soat mili bo'yicha necha gradusga burib quriladi.", "0", "0", "90", "180", "270"));
    private final IntSetting dx = add(new IntSetting("sharqqa-surish", "Chizmani sharqqa (manfiy: g'arbga) suradi.", 0, -64, 64));
    private final IntSetting dy = add(new IntSetting("balandga-surish", "Chizmani balandga (manfiy: yerga) suradi.", 0, -32, 64));
    private final IntSetting dz = add(new IntSetting("janubga-surish", "Chizmani janubga (manfiy: shimolga) suradi.", 0, -64, 64));
    private final IntSetting workers = add(new IntSetting("ishchilar", "Nechta ishchi quradi. Yetmasa, yangilari chaqiriladi.", 3, 1, 8));
    private final BoolSetting clear = add(new BoolSetting("joyni-tozalash", "Avval chizmaga xalaqit beradigan bloklarni kovlab tashlaydi.", true));
    private BlockPos at;
    private Level level;

    public BlueprintModule() {
        super("blueprint", "Uy yoki fermani botlarga qurdiradi: faylni tanlang, joyini belgilang, burib ko'ring va Qurish tugmasini bosing.", Category.AUTOPILOT);
        add(new ActionSetting("shu-yerga-qo'yish", "Chizmaning markazi qarab turgan joyingizga tushadi.", this::put));
        add(new ActionSetting("qurish", "Botlar qurishni boshlaydi.", this::build));
        add(new ActionSetting("to'xtatish", "Hamma qurilish missiyalarini bekor qiladi.", BlueprintModule::cancel));
        group("Joylashuv", turn, dx, dy, dz, clear);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    private int[] size() {
        int[] s = Blueprints.size(file.get());
        if (s == null) return null;
        return TURNS.indexOf(turn.get()) % 2 == 0 ? s : new int[] {s[2], s[1], s[0], s[3]};
    }

    private void put() {
        BlockPos p = Aim.spot();
        at = p;
        level = Minecraft.getInstance().level;
        dx.reset();
        dy.reset();
        dz.reset();
        if (!isEnabled()) Modules.setEnabled(this, true);
    }

    /** Chizmaning past burchagi. */
    private BlockPos corner(int[] s) {
        return at.offset(dx.get() - s[0] / 2, dy.get(), dz.get() - s[2] / 2);
    }

    private void build() {
        String f = file.get();
        if (f.isEmpty()) throw new IllegalStateException("Avval build-saver bilan uy saqlang yoki papkaga chizma soling");
        if (at == null || level != Minecraft.getInstance().level) put();
        int[] s = size();
        if (s == null) throw new IllegalStateException("Chizma o'qilmadi: " + f);
        BlockPos c = corner(s);
        ArmyView.share(f, () -> {
            int have = (int) ArmyView.units().stream().filter(u -> u.role().equals("worker")).count();
            if (have < workers.get()) {
                JsonObject w = ArmyView.cmd("spawn");
                w.addProperty("role", "worker");
                w.addProperty("count", workers.get() - have);
                ArmyView.send(w);
            }
            JsonObject o = ArmyView.cmd("mission");
            o.addProperty("preset", "schematic");
            o.addProperty("file", f);
            JsonArray p = new JsonArray();
            p.add(c.getX());
            p.add(c.getY());
            p.add(c.getZ());
            o.add("at", p);
            o.addProperty("rotate", TURNS.indexOf(turn.get()));
            o.addProperty("workers", workers.get());
            o.addProperty("clear", clear.get());
            ArmyView.send(o);
        });
    }

    private static void cancel() {
        int n = 0;
        for (var e : ArmyView.missions()) {
            JsonObject m = e.getAsJsonObject();
            if (!m.get("status").getAsString().equals("running")) continue;
            JsonObject o = ArmyView.cmd("cancel");
            o.addProperty("mission", m.get("id").getAsInt());
            ArmyView.send(o);
            n++;
        }
        if (n == 0) Chat.info("Ishlab turgan missiya yo'q");
    }

    @Override
    public List<Frame> frames() {
        int[] s = at == null || level != Minecraft.getInstance().level ? null : size();
        if (s == null) return List.of();
        BlockPos c = corner(s);
        return List.of(new Frame(c, c.offset(s[0] - 1, s[1] - 1, s[2] - 1), 0xFF7FB2FF, TURNS.indexOf(turn.get())));
    }

    @Override
    public String corner() {
        return dev.visudo.core.Corners.TOP_LEFT;
    }

    @Override
    public String title() {
        return "Chizma";
    }

    @Override
    public List<HudCard.Row> rows() {
        List<HudCard.Row> out = new ArrayList<>();
        out.add(new HudCard.Row("Fayl", file.shown(), 0));
        int[] s = size();
        if (s != null) out.add(new HudCard.Row("O'lchami", s[0] + " x " + s[1] + " x " + s[2] + ", " + s[3] + " blok", 0));
        for (var e : ArmyView.missions()) {
            JsonObject m = e.getAsJsonObject();
            if (m.get("status").getAsString().equals("running")) out.add(new HudCard.Row(m.get("title").getAsString(), m.get("progress").getAsInt() + "%", 0xFF7CE38B));
        }
        return out;
    }
}
