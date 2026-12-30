package dev.visudo.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Egasi botlarga bergan ismlar. Minecraft ismi: 3-16 ta lotin harfi, raqam yoki pastki chiziq. */
public final class BotNames {
    private static final List<String> offline = new ArrayList<>(), army = new ArrayList<>();

    private BotNames() {
    }

    public static boolean valid(String name) {
        return name.matches("[A-Za-z0-9_]{3,16}");
    }

    public static void setOffline(List<String> names) {
        offline.clear();
        offline.addAll(names);
    }

    public static List<String> offline() {
        return List.copyOf(offline);
    }

    /** {@code index}-bot uchun ism; yozilmagan, yaroqsiz yoki band bo'lsa {@code fallback}. */
    public static String offline(int index, String fallback, Predicate<String> taken) {
        String name = index < offline.size() ? offline.get(index).trim() : "";
        return valid(name) && !taken.test(name) ? name : fallback;
    }

    /** Keyingi yaratiladigan armiya botlari uchun navbatga qo'yadi. */
    public static synchronized void queueArmy(List<String> names) {
        army.clear();
        army.addAll(names);
    }

    /** Navbatdagi ism; yaroqsiz yoki band bo'lsa {@code fallback}. Har chaqiruv bitta ismni sarflaydi. */
    public static synchronized String army(String fallback, Predicate<String> taken) {
        String name = army.isEmpty() ? "" : army.remove(0).trim();
        return valid(name) && !taken.test(name) ? name : fallback;
    }
}
