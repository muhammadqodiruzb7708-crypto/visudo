package dev.visudo.client.modules;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.visudo.client.Chat;
import dev.visudo.client.VisudoClient;
import dev.visudo.client.army.ArmyView;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Bearing;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Waypoints;
import dev.visudo.menu.HudCard;
import dev.visudo.menu.Theme;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.level.Level;

/**
 * Sid qidirish: botlar belgilangan hududga yoyilib, kema, portal, qishloq, shaxta kabi inshootlarni topadi va bitta faylga yozadi.
 * Sid shu kuzatuvlardan hisoblanadi, keyin stronghold, qal'a va boshqa joylar kartada va kompasda ko'rinadi. Buyruq va kod kerak emas.
 */
public final class SeedMapModule extends Module implements CardModule {
    /** Hisoblangan joy: o'yin kaliti, nomi, joyi, Netherdami, egasigacha masofa. */
    private record Place(String kind, String title, int x, int z, boolean nether, double far) {
    }

    private static final Map<String, String> KINDS = new LinkedHashMap<>();

    static {
        KINDS.put("strongholds", "Stronghold");
        KINDS.put("fortress", "Nether qal'asi");
        KINDS.put("bastion", "Bastion");
        KINDS.put("villages", "Qishloq");
        KINDS.put("ancient_cities", "Qadimiy shahar");
        KINDS.put("trial_chambers", "Sinov xonalari");
        KINDS.put("woodland_mansions", "O'rmon qasri");
        KINDS.put("ocean_monuments", "Okean ibodatxonasi");
        KINDS.put("pillager_outposts", "Bosqinchi minorasi");
        KINDS.put("desert_pyramids", "Cho'l piramidasi");
        KINDS.put("jungle_temples", "O'rmon ibodatxonasi");
        KINDS.put("shipwrecks", "Cho'kkan kema");
        KINDS.put("ruined_portals", "Vayrona portal");
        KINDS.put("igloos", "Iglu");
        KINDS.put("swamp_huts", "Jodugar uyi");
        KINDS.put("trail_ruins", "Yo'l xarobalari");
    }

    private final IntSetting zone = add(new IntSetting("hudud-radiusi", "Razvedkachilar shu radius (blok) ichini kezadi. Katta hudud - ko'proq inshoot.", 1500, 200, 6000));
    private final IntSetting scouts = add(new IntSetting("razvedkachilar", "Tugma bosilganda nechta bot chiqadi.", 4, 1, 16));
    private final BoolSetting survival = add(new BoolSetting("survival", "Botlar survival qiladi: och qoladi, yaralanadi, ovqatini o'zi topadi. O'chirilsa, ular hech narsaga muhtoj emas.", true));
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Karta ekranning qaysi burchagida turadi.", Corners.BOTTOM_RIGHT, Corners.ALL));
    private final IntSetting lines = add(new IntSetting("kartada-nechta-joy", "Sid topilgach, eng yaqin nechta joy ko'rinadi.", 6, 1, 12));
    private final ChoiceSetting kind = add(new ChoiceSetting("joy-turi", "Quyidagi tugmalar qaysi turdagi eng yaqin joy bilan ishlaydi.", "Stronghold", KINDS.values().toArray(new String[0])));

    public SeedMapModule() {
        super("seed-map", "Botlar hududni kezib, ko'rgan inshootlaridan dunyo sidini hisoblab topadi. Keyin End portali, qal'a va boshqa joylar ma'lum bo'ladi.", Category.AUTOPILOT);
        group("Razvedka", zone, scouts, survival,
            add(new ActionSetting("shu-yerdan-razvedka", "Botlar siz turgan joy atrofidagi hududga yoyiladi. Ko'rgan inshootlarini bitta faylga yig'adi.", () -> scout(false))),
            add(new ActionSetting("qaragan-joydan-razvedka", "Hududning markazi qarab turgan joyingiz bo'ladi.", () -> scout(true))),
            add(new ActionSetting("razvedkani-to'xtatish", "Razvedkachilar joyida qoladi.", SeedMapModule::halt)));
        group("Topilgan joylar", kind,
            add(new ActionSetting("kompasga-belgilash", "Eng yaqin shunday joyni saqlangan joylarga qo'shadi: kompas va Autopilot uni ko'radi.", this::mark)),
            add(new ActionSetting("botlarni-yuborish", "Hamma botlar o'sha joyga yo'l oladi.", this::send)),
            add(new ActionSetting("sidni-nusxalash", "Topilgan sidni nusxalaydi.", SeedMapModule::copy)));
        group("Karta", corner, lines);
    }

    private static JsonObject atlas() {
        return ArmyView.atlas();
    }

    private void scout(boolean aim) {
        JsonObject s = ArmyView.cmd("spawn");
        s.addProperty("role", "worker");
        s.addProperty("count", scouts.get());
        s.addProperty("survive", survival.get());
        ArmyView.send(s);
        JsonObject o = ArmyView.cmd("order");
        o.addProperty("kind", "scout");
        o.addProperty("units", "selected"); // hozirgina kelganlar tanlangan bo'ladi
        o.addProperty("radius", zone.get());
        if (aim) {
            net.minecraft.core.BlockPos p = Aim.spot();
            o.add("at", at(p.getX(), p.getY(), p.getZ()));
        }
        ArmyView.send(o);
    }

    private static JsonArray at(double x, double y, double z) {
        JsonArray a = new JsonArray();
        a.add(x + 0.5);
        a.add(y);
        a.add(z + 0.5);
        return a;
    }

    private static void halt() {
        JsonObject o = ArmyView.cmd("order");
        o.addProperty("kind", "stop");
        o.addProperty("units", "role:worker");
        ArmyView.send(o);
    }

    private static void copy() {
        JsonElement seed = atlas().get("seed");
        if (seed == null) throw new IllegalStateException("Sid hali topilmadi");
        Minecraft.getInstance().keyboardHandler.setClipboard(seed.getAsString());
        Chat.info("Sid nusxalandi: " + seed.getAsString());
    }

    private static List<Place> places() {
        List<Place> out = new ArrayList<>();
        LocalPlayer p = Minecraft.getInstance().player;
        JsonArray a = atlas().getAsJsonArray("spots");
        if (p == null || a == null) return out;
        boolean hell = p.level().dimension() == Level.NETHER;
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            boolean nether = o.get("n").getAsBoolean();
            // boshqa olamdagi joy uchun masofa portal hisobida (Netherda 1 blok = 8 blok)
            double k = nether == hell ? 1 : nether ? 0.125 : 8;
            double far = Math.hypot(o.get("x").getAsInt() - p.getX() * k, o.get("z").getAsInt() - p.getZ() * k);
            out.add(new Place(o.get("k").getAsString(), KINDS.getOrDefault(o.get("k").getAsString(), o.get("t").getAsString()), o.get("x").getAsInt(), o.get("z").getAsInt(), nether, far));
        }
        out.sort(Comparator.comparingDouble(Place::far));
        return out;
    }

    private Place chosen() {
        for (Place p : places()) if (p.title.equals(kind.get())) return p;
        throw new IllegalStateException(atlas().has("seed") ? "Yaqin atrofda bunday joy yo'q" : "Sid hali topilmadi: avval razvedka yuboring");
    }

    private void mark() {
        Place p = chosen();
        String name = p.title.replace("'", "").replace(' ', '-').toLowerCase(java.util.Locale.ROOT);
        if (!Waypoints.shared().add(name, p.x, p.nether ? 64 : 70, p.z, p.nether ? "nether" : "overworld")) throw new IllegalStateException("Saqlangan joylar ro'yxati to'lgan");
        VisudoClient.saveWaypoints();
        Chat.info("Belgilandi: " + name + " (" + p.x + ", " + p.z + (p.nether ? ", Nether)" : ")"));
    }

    private void send() {
        Place p = chosen();
        if (p.nether != (Minecraft.getInstance().level.dimension() == Level.NETHER)) throw new IllegalStateException(p.nether ? "Bu joy Netherda: avval botlar bilan Netherga o'ting" : "Bu joy oddiy olamda");
        JsonObject o = ArmyView.cmd("order");
        o.addProperty("kind", "move");
        o.addProperty("units", "all");
        o.add("at", at(p.x, 70, p.z));
        ArmyView.send(o);
    }

    @Override
    protected void onEnable() {
        ArmyView.need();
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    @Override
    public String corner() {
        return corner.get();
    }

    @Override
    public String title() {
        return "Sid xaritasi";
    }

    @Override
    public List<HudCard.Row> rows() {
        List<HudCard.Row> out = new ArrayList<>();
        JsonObject a = atlas();
        LocalPlayer p = Minecraft.getInstance().player;
        if (!ClientArmy.active() || p == null || !a.has("status")) return out;
        if (a.has("seed")) {
            out.add(new HudCard.Row("Sid", a.get("seed").getAsString(), Theme.GOOD));
            java.util.Set<String> had = new java.util.HashSet<>();
            boolean hell = p.level().dimension() == Level.NETHER;
            List<Place> all = places();
            all.sort(Comparator.comparingInt(q -> q.kind.equals("strongholds") ? 0 : q.kind.equals("fortress") ? 1 : 2)); // ajdahoga yo'l doim tepada, qolgani yaqinligicha
            for (Place q : all) {
                if (out.size() > lines.get() || !had.add(q.kind)) continue;
                double k = q.nether == hell ? 1 : q.nether ? 0.125 : 8;
                String way = Bearing.side(Bearing.relative(Bearing.yawTo(q.x - p.getX() * k, q.z - p.getZ() * k), p.getYRot()));
                out.add(new HudCard.Row(q.title, q.nether == hell ? Math.round(q.far) + " m, " + way : q.x + ", " + q.z, 0));
            }
            return out;
        }
        out.add(new HudCard.Row("Holat", a.get("status").getAsString(), 0));
        out.add(new HudCard.Row("Ma'lumot", a.get("percent").getAsInt() + "%", Theme.WARN));
        JsonArray r = a.getAsJsonArray("relics");
        out.add(new HudCard.Row("Topilgan inshoot", String.valueOf(r.size()), 0));
        out.add(new HudCard.Row("Biomlar", a.get("biomes").getAsString(), 0));
        for (int i = r.size() - 1; i >= Math.max(0, r.size() - 3); i--) {
            JsonObject o = r.get(i).getAsJsonObject();
            out.add(new HudCard.Row(o.get("t").getAsString(), o.get("x").getAsInt() + ", " + o.get("z").getAsInt(), 0));
        }
        return out;
    }
}
