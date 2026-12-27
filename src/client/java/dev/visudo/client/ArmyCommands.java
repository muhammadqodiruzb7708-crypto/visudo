package dev.visudo.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.visudo.client.army.ArmyHub;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.client.modules.ArmyModule;
import dev.visudo.core.Modules;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;

/**
 * /visudo army spawn | list | select | move | attackmove | guard | patrol | follow | stop | mission | ai | confirm |
 * reject | cancel | disband | web. Every command becomes the same JSON the web page sends, so both are checked alike.
 */
final class ArmyCommands {
    private static final String[] SUBS = {"spawn", "list", "select", "move", "attackmove", "guard", "patrol", "follow", "stop", "mission",
        "ai", "confirm", "reject", "cancel", "disband", "web", "help"};

    private ArmyCommands() {
    }

    static LiteralArgumentBuilder<FabricClientCommandSource> node() {
        LiteralArgumentBuilder<FabricClientCommandSource> army = ClientCommandManager.literal("army");
        for (String sub : SUBS) {
            army.then(ClientCommandManager.literal(sub)
                .executes(c -> run(c.getSource(), sub, ""))
                .then(ClientCommandManager.argument("args", StringArgumentType.greedyString())
                    .executes(c -> run(c.getSource(), sub, StringArgumentType.getString(c, "args")))));
        }
        return army;
    }

    private static int run(FabricClientCommandSource src, String sub, String args) {
        try {
            String[] t = args.isBlank() ? new String[0] : args.trim().split("\\s+");
            Minecraft mc = Minecraft.getInstance();
            if (sub.equals("help")) {
                help(src);
                return 1;
            }
            if (!ClientArmy.active()) {
                dev.visudo.core.Module m = Modules.get("army");
                if (m == null) return Commands.fail(src, "armiya moduli yo'q");
                if (!Modules.setEnabled(m, true) || !ClientArmy.active()) return Commands.fail(src, "armiya yoqilmadi (yakka o'yinda yoki visudo o'rnatilgan serverda ishlaydi)");
            }
            switch (sub) {
                case "list" -> {
                    if (ClientArmy.isRemote()) {
                        Commands.reply(src, "armiya serverda: ro'yxat uchun veb panel yoki serverda /army status");
                        return 1;
                    }
                    List<String> l = ArmyHub.listing();
                    if (l.isEmpty()) Commands.reply(src, "birlik yo'q: /visudo army spawn soldier 3");
                    for (String line : l) Commands.reply(src, line);
                    return 1;
                }
                case "web" -> {
                    if (t.length > 0 && t[0].equalsIgnoreCase("off")) {
                        ArmyHub.stopWeb();
                        Commands.reply(src, "veb panel yopildi");
                    } else {
                        ClientArmy.openWeb();
                    }
                    return 1;
                }
                default -> {
                }
            }
            JsonObject o = build(sub, t, mc);
            ClientArmy.submit(o, m -> Commands.reply(src, m), m -> Commands.fail(src, m));
            return 1;
        } catch (IllegalArgumentException e) {
            return Commands.fail(src, e.getMessage() == null ? "xato" : e.getMessage());
        }
    }

    private static void help(FabricClientCommandSource src) {
        for (String s : new String[] {
            "army spawn <soldier|archer|worker> [soni]  - birlik yaratadi",
            "army select all|none|soldier|archer|worker|<id...>",
            "army move <x> [y] <z>   (~ = sizning joyingiz)   |  army attackmove <x> [y] <z>",
            "army guard <x> <z> [radius]  |  army patrol <x1> <z1> <x2> <z2> ...  |  army follow  |  army stop",
            "army mission clear <x1 y1 z1 x2 y2 z2> [ishchi]",
            "army mission build <x1 y1 z1 x2 y2 z2> <blok> [solid|hollow|walls|floor|roof] [ishchi]",
            "army mission house <x1 y1 z1 x2 y2 z2> [devor] [pol] [tom]",
            "army mission schematic <fayl> [x y z] [ishchi] [noclear]  - visudo/schematics dagi .schem yoki .litematic ni quradi",
            "army mission assault <x y z> [askar] [o'qchi]  |  army mission guard <x y z> [radius] [soniya]",
            "army ai <matn>, army confirm, army reject, army cancel <missiya>, army disband [all], army web [off]",
            "Tayoqcha (stick): yerga o'ng tugma = yurish, Shift = hujum bilan yurish, dushman = hujum, birlik = tanlash, havo = hammasini tanlash"}) {
            Commands.reply(src, s);
        }
    }

    private static double num(String tok, double base) {
        if (tok.startsWith("~")) {
            String rest = tok.substring(1);
            return base + (rest.isEmpty() ? 0 : parse(rest));
        }
        return parse(tok);
    }

    private static double parse(String s) {
        try {
            double v = Double.parseDouble(s);
            if (Double.isNaN(v) || Double.isInfinite(v)) throw new NumberFormatException();
            return v;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("son kutilgan edi: " + s);
        }
    }

    private static boolean isNum(String s) {
        if (s.startsWith("~")) return s.length() == 1 || isNum(s.substring(1));
        try {
            Double.parseDouble(s);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private static JsonArray box(String[] t, int from, Minecraft mc) {
        if (t.length < from + 6) throw new IllegalArgumentException("6 ta koordinata kerak: x1 y1 z1 x2 y2 z2");
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        JsonArray a = new JsonArray();
        for (int i = 0; i < 6; i++) {
            double base = i % 3 == 0 ? px : i % 3 == 1 ? py : pz;
            a.add(Math.floor(num(t[from + i], base)));
        }
        return a;
    }

    private static JsonArray point(String[] t, int from, int n, Minecraft mc) {
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        JsonArray a = new JsonArray();
        if (n == 2) {
            a.add(num(t[from], px));
            a.add(num(t[from + 1], pz));
        } else {
            a.add(num(t[from], px));
            a.add(num(t[from + 1], py));
            a.add(num(t[from + 2], pz));
        }
        return a;
    }

    private static int optInt(String[] t, int i, int def) {
        if (i >= t.length) return def;
        try {
            return Integer.parseInt(t[i]);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("butun son kutilgan edi: " + t[i]);
        }
    }

    private static JsonObject build(String sub, String[] t, Minecraft mc) {
        JsonObject o = new JsonObject();
        switch (sub) {
            case "spawn" -> {
                if (t.length < 1) throw new IllegalArgumentException("rol kerak: soldier, archer yoki worker");
                o.addProperty("type", "spawn");
                o.addProperty("role", t[0]);
                o.addProperty("count", optInt(t, 1, 1));
            }
            case "select" -> {
                o.addProperty("type", "select");
                if (t.length == 0) throw new IllegalArgumentException("all, none, soldier, archer, worker yoki id'lar");
                String w = t[0].toLowerCase(Locale.ROOT);
                if (w.equals("none")) {
                    o.addProperty("mode", "clear");
                } else {
                    o.addProperty("mode", "set");
                    if (w.equals("all")) {
                        o.addProperty("units", "all");
                    } else if (w.equals("soldier") || w.equals("archer") || w.equals("worker")) {
                        o.addProperty("units", "role:" + w);
                    } else {
                        JsonArray ids = new JsonArray();
                        for (String id : t) ids.add(id);
                        o.add("units", ids);
                    }
                }
            }
            case "move", "attackmove" -> {
                o.addProperty("type", "order");
                o.addProperty("kind", sub.equals("move") ? "move" : "attack_move");
                if (t.length == 2 && isNum(t[0]) && isNum(t[1])) o.add("at", point(t, 0, 2, mc));
                else if (t.length == 3 && isNum(t[0]) && isNum(t[1]) && isNum(t[2])) o.add("at", point(t, 0, 3, mc));
                else throw new IllegalArgumentException("nuqta kerak: <x> <z> yoki <x> <y> <z> (~ = sizning joyingiz)");
            }
            case "guard" -> {
                o.addProperty("type", "order");
                o.addProperty("kind", "guard");
                if (t.length < 2) throw new IllegalArgumentException("guard <x> <z> [radius]");
                o.add("at", point(t, 0, 2, mc));
                if (t.length > 2) o.addProperty("radius", parse(t[2]));
            }
            case "patrol" -> {
                o.addProperty("type", "order");
                o.addProperty("kind", "patrol");
                if (t.length < 4 || t.length % 2 != 0) throw new IllegalArgumentException("patrol <x1> <z1> <x2> <z2> ... (juft sonlar)");
                JsonArray pts = new JsonArray();
                for (int i = 0; i + 1 < t.length; i += 2) pts.add(point(t, i, 2, mc));
                o.add("points", pts);
            }
            case "follow", "stop" -> {
                o.addProperty("type", "order");
                o.addProperty("kind", sub);
            }
            case "mission" -> mission(o, t, mc);
            case "ai" -> {
                if (t.length == 0) throw new IllegalArgumentException("nima qilish kerakligini yozing");
                o.addProperty("type", "ai");
                o.addProperty("prompt", String.join(" ", t));
            }
            case "confirm", "reject" -> o.addProperty("type", sub);
            case "cancel" -> {
                o.addProperty("type", "cancel");
                o.addProperty("mission", optInt(t, 0, 0));
            }
            case "disband" -> {
                o.addProperty("type", "disband");
                if (t.length > 0 && t[0].equalsIgnoreCase("all")) o.addProperty("units", "all");
            }
            default -> throw new IllegalArgumentException("noma'lum buyruq");
        }
        return o;
    }

    private static void mission(JsonObject o, String[] t, Minecraft mc) {
        if (t.length == 0) throw new IllegalArgumentException("clear, build, house, schematic, assault yoki guard");
        String kind = t[0].toLowerCase(Locale.ROOT);
        o.addProperty("type", "mission");
        o.addProperty("preset", kind);
        switch (kind) {
            case "clear" -> {
                o.add("box", box(t, 1, mc));
                o.addProperty("workers", optInt(t, 7, 2));
            }
            case "build" -> {
                o.add("box", box(t, 1, mc));
                if (t.length < 8) throw new IllegalArgumentException("blok nomi kerak: build <6 koordinata> <blok> [shakl] [ishchi]");
                o.addProperty("block", t[7]);
                int next = 8;
                if (t.length > next && !isNum(t[next])) o.addProperty("shape", t[next++]);
                o.addProperty("workers", optInt(t, next, 2));
                o.addProperty("clear", true);
            }
            case "house" -> {
                o.add("box", box(t, 1, mc));
                if (t.length > 7) o.addProperty("wall", t[7]);
                if (t.length > 8) o.addProperty("floor", t[8]);
                if (t.length > 9) o.addProperty("roof", t[9]);
                o.addProperty("workers", 3);
            }
            case "schematic" -> {
                o.addProperty("file", t.length > 1 ? t[1] : "");
                int next = 2;
                if (t.length > 4 && isNum(t[2]) && isNum(t[3]) && isNum(t[4])) {
                    o.add("at", point(t, 2, 3, mc));
                    next = 5;
                } else {
                    o.add("at", point(new String[] {"~2", "~", "~2"}, 0, 3, mc)); // sizdan ikki blok narida
                }
                if (t.length > next && isNum(t[next])) o.addProperty("workers", optInt(t, next++, 2));
                boolean keep = t.length > next && t[next].equalsIgnoreCase("noclear");
                if (keep) next++;
                if (t.length > next) throw new IllegalArgumentException("tushunarsiz: " + t[next] + " (schematic <fayl> [x y z] [ishchi] [noclear])");
                o.addProperty("clear", !keep);
            }
            case "assault" -> {
                if (t.length < 4) throw new IllegalArgumentException("assault <x> <y> <z> [askar] [o'qchi]");
                o.add("at", point(t, 1, 3, mc));
                o.addProperty("soldiers", optInt(t, 4, 3));
                o.addProperty("archers", optInt(t, 5, 2));
            }
            case "guard" -> {
                if (t.length < 4) throw new IllegalArgumentException("guard <x> <y> <z> [radius] [soniya]");
                o.add("at", point(t, 1, 3, mc));
                o.addProperty("radius", t.length > 4 ? parse(t[4]) : 10);
                o.addProperty("seconds", optInt(t, 5, 120));
                o.addProperty("soldiers", 2);
                o.addProperty("archers", 1);
            }
            default -> throw new IllegalArgumentException("noma'lum missiya: " + kind);
        }
    }
}
