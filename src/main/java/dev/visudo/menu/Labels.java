package dev.visudo.menu;

import java.util.HashMap;
import java.util.Map;

/**
 * Menyuda ko'rinadigan o'zbekcha nomlar. Sozlamaning asl (inglizcha) nomi fayl va buyruqlarda o'zgarmaydi, shuning uchun eski
 * sozlamalar ham ishlayveradi.
 */
final class Labels {
    private static final Map<String, String> TITLES = new HashMap<>(), VALUES = new HashMap<>();

    private Labels() {
    }

    private static void t(String... kv) {
        for (int i = 0; i < kv.length; i += 2) TITLES.put(kv[i], kv[i + 1]);
    }

    private static void v(String... kv) {
        for (int i = 0; i < kv.length; i += 2) VALUES.put(kv[i], kv[i + 1]);
    }

    static {
        t("speed", "Tezlik", "corner", "Ekrandagi joyi", "range", "Masofa", "players", "O'yinchilar", "passive", "Tinch hayvonlar", "hostile", "Dushman moblar", "radius", "Radius", "health", "Jon",
            "delay", "Kechikish", "vertical", "Tik tezlik", "turn", "Burilish tezligi", "style", "Ko'rinishi", "count", "Nechta", "any-block", "Har qanday blok", "width", "Kengligi", "target", "Nishon",
            "rotate", "Nishonga burilish", "nether", "Nether", "mode", "Rejim", "length", "Uzunligi", "items", "Buyumlar", "height", "Balandligi", "fov", "Ko'rish burchagi", "distance", "Masofani yozish",
            "cooldown", "Tiklanish", "compass", "Kompasda", "army", "Qo'shin", "web", "Veb-panel", "weapon", "Qurolni o'zi oladi", "wand", "Buyruq tayoqchasi", "walk", "O'zi yuradi", "vertical-speed", "Tik tezlik",
            "uses", "Qolgan ishlatish", "tower", "Ustun qurish", "tool-safe", "Asbobni asrash", "tool", "Asbob holati", "timeout", "Vaqt chegarasi", "target-range", "Nishon masofasi", "takeoff", "O'zi uchadi",
            "switch", "Kristalni qo'lga olish", "supply", "Material", "sprint", "Yugurib borish", "sound", "Yetganda ovoz", "slots", "Bo'sh kataklar", "seconds", "Soniya", "search", "Qidiruv hajmi",
            "safe", "Xavfsiz", "rotten-flesh", "Chirigan go'sht", "rocket-speed", "Raketa chegarasi", "render-distance", "Ko'rish masofasi", "rails", "Chetdagi to'siq", "quiet", "Jim rejim",
            "pulse", "Yonib-o'chish", "port", "Port", "place-range", "Qo'yish masofasi", "place-delay", "Qo'yish oralig'i", "percent", "Foiz", "per-tick", "Bir tikda", "particles", "Zarralar",
            "ores-only", "Faqat rudalar", "mine", "Yo'lni kovlash", "min-health", "Eng kam jon", "min-durability", "Eng kam chidamlilik", "min-damage", "Eng kam zarar", "max-units", "Eng ko'p bot",
            "max-self", "O'zimga eng ko'p zarar", "max-fall", "Eng baland sakrash", "max-blocks", "Eng ko'p blok", "loop", "Takrorlash", "limit", "Eng ko'pi", "light", "Yorug'lik", "lan", "Telefondan kirish",
            "keep-floor", "Polni qoldirish", "jump", "Sakrash", "item", "Buyum", "hunger", "Ochlik", "hover", "Havoda turish", "ground-hits", "Yerda ham urish", "from", "Boshlanishi", "fps", "Kadr tezligi",
            "food", "To'qlik", "follow-pitch", "Qaragan tomonga", "fade", "Uzoqda xira", "facing", "Qaragan tomon", "face-place", "Zaif nishon chegarasi", "entities", "Maxluqlar", "dive-range", "Sho'ng'ish masofasi",
            "dirt", "Tuproq", "direction", "Yo'nalish", "death", "O'lgan joy", "crash-guard", "Urilishdan saqlash", "color-players", "O'yinchilar rangi", "color-passive", "Hayvonlar rangi",
            "color-items", "Buyumlar rangi", "color-hostile", "Dushmanlar rangi", "color-army", "Qo'shin rangi", "color", "Rang", "cobblestone", "Tosh", "clock", "Soat", "clicks-per-tick", "Tikda bosish",
            "card", "Kartada", "break-range", "Urish masofasi", "break-delay", "Urish oralig'i", "below", "Shundan kam bo'lsa", "auto-firework", "Raketani o'zi yoqadi", "animation", "Harakat", "ahead", "Oldindan qator",
            "accel", "Tezlanish", "coal", "Ko'mir", "copper", "Mis", "iron", "Temir", "gold", "Oltin", "redstone", "Redstone", "lapis", "Lazurit", "diamond", "Olmos", "emerald", "Zumrad", "quartz", "Kvars",
            "debris", "Qadimgi qoldiq", "ancient-debris", "Qadimgi qoldiq", "end", "End");
        v("basic", "Oddiy", "iron", "Temir", "diamond", "Olmos", "netherite", "Nezerit", "inventory", "Inventardan", "unlimited", "Cheksiz", "stick", "Tayoq", "blaze_rod", "Blaze tayog'i", "bone", "Suyak",
            "feather", "Pat", "off", "Yo'q", "auto", "O'zi", "north", "Shimol", "south", "Janub", "east", "Sharq", "west", "G'arb", "notes", "Notalar", "hearts", "Yuraklar", "flame", "Olov", "stars", "Yulduzlar",
            "hand", "Qo'ldagi", "hammasi", "Hammasi", "askarlar", "Askarlar", "o'qchilar", "O'qchilar", "ishchilar", "Ishchilar", "tanlanganlar", "Tanlanganlar", "0", "0\u00b0", "90", "90\u00b0", "180", "180\u00b0", "270", "270\u00b0");
    }

    static String title(String name) {
        String t = TITLES.get(name);
        if (t != null) return t;
        // o'zbekcha nomlar: "karta-soyasi" -> "Karta soyasi"
        String s = name.replace('-', ' ').replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String value(String raw) {
        String t = VALUES.get(raw);
        if (t != null) return t;
        return raw.isEmpty() ? raw : Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }
}
