package dev.visudo.client.modules;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.visudo.client.Chat;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import net.minecraft.client.Minecraft;

/**
 * A small army of your own: soldiers, archers and workers that follow orders from a web page, from the wand (a stick
 * by default) and from /visudo army commands. Works in singleplayer and in a world you opened to LAN.
 */
public final class ArmyModule extends Module {
    private static ArmyModule instance;

    private final BoolSetting web = add(new BoolSetting("web", "Veb boshqaruv panelini ochadi (faqat shu kompyuterdan, kalit bilan).", true));
    private final IntSetting port = add(new IntSetting("port", "Veb panel porti (band bo'lsa keyingisi olinadi).", 8765, 1024, 65000));
    private final BoolSetting lan = add(new BoolSetting("lan", "Panelni tarmoqdagi boshqa qurilmalarga (telefon) ham ochadi. Kalit baribir kerak.", false));
    private final ChoiceSetting wand = add(new ChoiceSetting("wand", "Buyruq tayoqchasi: qo'lda tutib o'ng tugma bilan boshqarasiz.", "stick", "stick", "blaze_rod", "bone", "feather", "off"));
    private final BoolSetting quiet = add(new BoolSetting("quiet", "Birliklarning o'yinga kirish va yutuq xabarlarini chatdan yashiradi.", true));
    private final IntSetting maxUnits = add(new IntSetting("max-units", "Eng ko'p birlik soni.", 24, 1, 64));
    private final ChoiceSetting supply = add(new ChoiceSetting("supply", "Qurilish materiali: inventardan olinadi yoki cheksiz.", "inventory", "inventory", "unlimited"));

    private final BoolSetting gather = add(new BoolSetting("material-topish", "Qurilishda blok yetmasa, ishchilar o'zlari kovlab, yasab, eritib topadi.", true));
    private final ChoiceSetting kit = add(new ChoiceSetting("aslaha", "Yangi askar va o'qchilarning jihozi.", "basic", "basic", "iron", "diamond", "netherite"));
    private final IntSetting count = add(new IntSetting("soni", "Tugma bosilganda nechta bot yaratiladi.", 3, 1, 16));
    private final ChoiceSetting who = add(new ChoiceSetting("kimga", "Quyidagi buyruqlar kimga beriladi.", "hammasi", "hammasi", "askarlar", "o'qchilar", "ishchilar", "tanlanganlar"));

    private boolean pendingOff;

    public ArmyModule() {
        super("army", "Armiya: askar, o'qchi va ishchilar. Hammasi shu yerdagi tugmalar va veb panel bilan boshqariladi.", Category.AUTOPILOT);
        instance = this;
        group("Yangi botlar", kit, count,
            button("askar-yaratish", "Tanlangan miqdorda askar keladi.", () -> spawn("soldier", false)),
            button("o'qchi-yaratish", "Tanlangan miqdorda o'qchi keladi.", () -> spawn("archer", false)),
            button("ishchi-yaratish", "Tanlangan miqdorda ishchi keladi.", () -> spawn("worker", false)),
            button("survival-ishchi", "Qo'li bo'sh keladi, hamma narsani o'zi topadi.", () -> spawn("worker", true)));
        group("Buyruqlar", who,
            button("ortimdan-yurish", "Sizga ergashadi.", () -> order("follow", false)),
            button("qaragan-joyga-yurish", "Qarab turgan joyingizga boradi.", () -> order("move", true)),
            button("qaragan-joyga-hujum", "Yo'lda uchragan moblarni urib boradi.", () -> order("attack_move", true)),
            button("shu-joyni-qo'riqlash", "Qarab turgan joyingizni qo'riqlaydi.", () -> order("guard", true)),
            button("mashq-jangi", "Askar siz bilan jang qiladi. Kim zaiflashsa, jang to'xtaydi va ikkalangiz davolanasiz.", () -> order("spar", false)),
            button("to'xtash", "Ishini tashlab, joyida turadi.", () -> order("stop", false)),
            button("tarqatib-yuborish", "Tanlangan botlar o'yindan chiqadi.", () -> {
                JsonObject o = ArmyView.cmd("disband");
                units(o);
                ArmyView.send(o);
            }));
        group("Mustaqil ishlar", gather,
            button("survivalga-chiqish", "O'zlari yog'och, tosh, temir topib, jihozlanadi.", () -> order("survive", false)),
            button("olmosgacha-jihozlanish", "Noldan boshlab yog'och, tosh, temir va olmos asbob-zirh yasaydi.", () -> order("gear", false)),
            button("speedrun", "Noldan ajdahogacha: jihoz, Nether, blaze, ender ko'zi, stronghold, End. Halok bo'lsa, qaytadan boshlaydi.", () -> order("speedrun", false)),
            button("dehqonchilik", "Ishchilar qarab turgan daladagi pishgan ekinni yig'ib, qayta ekadi va sandiqqa soladi.", () -> order("farm", true)),
            button("baliq-ovi", "Qarab turgan suv yonida baliq tutadi, ovini sandiqqa soladi.", () -> order("fish", true)));
        group("Veb-panel", web, port, lan, button("veb-panelni-ochish", "Boshqaruv sahifasini brauzerda ochadi.", ArmyModule::browser));
        group("Qo'shimcha", wand, quiet, maxUnits, supply);
        showIf(web::get, port, lan);
    }

    private ActionSetting button(String name, String description, Runnable run) {
        return add(new ActionSetting(name, description, run));
    }

    private void spawn(String role, boolean survive) {
        JsonObject o = ArmyView.cmd("spawn");
        o.addProperty("role", role);
        o.addProperty("count", count.get());
        o.addProperty("survive", survive);
        ArmyView.send(o);
    }

    private void units(JsonObject o) {
        o.addProperty("units", switch (who.get()) {
            case "askarlar" -> "role:soldier";
            case "o'qchilar" -> "role:archer";
            case "ishchilar" -> "role:worker";
            case "tanlanganlar" -> "selected";
            default -> "all";
        });
    }

    private void order(String kind, boolean point) {
        JsonObject o = ArmyView.cmd("order");
        o.addProperty("kind", kind);
        units(o);
        if (point) {
            net.minecraft.core.BlockPos p = Aim.spot();
            JsonArray at = new JsonArray();
            at.add(p.getX() + 0.5);
            at.add(p.getY());
            at.add(p.getZ() + 0.5);
            o.add("at", at);
        }
        ArmyView.send(o);
    }

    private static void browser() {
        ArmyView.need();
        ClientArmy.openWeb();
        String url = dev.visudo.client.army.ArmyHub.webUrl();
        if (url != null) net.minecraft.util.Util.getPlatform().openUri(url);
    }

    public static boolean autoGather() {
        return instance == null || instance.gather.get();
    }

    public static String kit() {
        return instance == null ? "basic" : instance.kit.get();
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public static boolean webOn() {
        return instance == null || instance.web.get();
    }

    public static int port() {
        return instance == null ? 8765 : instance.port.get();
    }

    public static boolean lan() {
        return instance != null && instance.lan.get();
    }

    public static String wandName() {
        return instance == null ? "stick" : instance.wand.get();
    }

    public static boolean quiet() {
        return instance == null || instance.quiet.get();
    }

    public static int maxUnits() {
        return instance == null ? 24 : instance.maxUnits.get();
    }

    public static boolean unlimitedSupply() {
        return instance != null && instance.supply.get().equals("unlimited");
    }

    public static ArmyModule get() {
        return instance;
    }

    @Override
    protected void onEnable() {
        pendingOff = false;
        String err = ClientArmy.start(Minecraft.getInstance());
        if (err != null) {
            Chat.info(err);
            pendingOff = true;
            return;
        }
        if (!ClientArmy.isRemote()) Chat.info("Armiya yoqildi. Botlarni army modulidagi tugmalar yoki veb panel bilan yarating");
    }

    @Override
    protected void onDisable() {
        ClientArmy.stop();
    }

    @Override
    protected void onTick() {
        if (pendingOff || !ClientArmy.active()) {
            pendingOff = false;
            Modules.setEnabled(this, false);
        }
    }
}
