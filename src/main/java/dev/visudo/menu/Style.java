package dev.visudo.menu;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** The look of the menu chosen by the user: layout, colours, language, animation and background picture. */
public final class Style {
    public enum Layout {COLUMNS, SIDEBAR, TILES}

    public enum Anim {SLIDE, DROP, FADE, ZOOM, NONE}

    public enum Lang {UZ, EN, RU}

    /** A group of colours that changes together. */
    public enum Part {
        ACCENT("Asosiy rang", 0x7468FF, 0x9C92FF, 0x5547E8, 0xB9B2FF, 0x5A4EE6),
        PANEL("Panel rangi", 0x1D1C33, 0x12111F, 0x181725, 0x34334A, 0x1C1B2B, 0x090812, 0x2E2D44, 0x414057),
        BACK("Orqa fon", 0x0B0A1A, 0x050410),
        TEXT("Matn rangi", 0xEFEFF7, 0xFFFFFF, 0xA6A6BC, 0xCDCDDC, 0x8888A0);

        public final String label;
        private final int[] colours;

        Part(String label, int... colours) {
            this.label = label;
            this.colours = colours;
        }

        public int base() {
            return colours[0];
        }
    }

    public Layout layout = Layout.COLUMNS;
    public Anim anim = Anim.SLIDE;
    public Lang lang = Lang.UZ;
    /** File name inside the backgrounds folder, or empty for none. */
    public String background = "";
    private final int[] rgb = new int[Part.values().length];
    private Path file;

    public Style() {
        resetColours();
    }

    public int colour(Part p) {
        return rgb[p.ordinal()];
    }

    public void colour(Part p, int value) {
        rgb[p.ordinal()] = value & 0xFFFFFF;
    }

    public void resetColours() {
        for (Part p : Part.values()) rgb[p.ordinal()] = p.base();
    }

    /** Replaces a menu colour with the chosen one, keeping the alpha and the shade's distance from its base. */
    public int map(int argb) {
        int c = argb & 0xFFFFFF;
        for (Part p : Part.values()) {
            if (rgb[p.ordinal()] == p.base()) continue;
            for (int known : p.colours) {
                if (known != c) continue;
                int out = 0;
                for (int sh = 0; sh <= 16; sh += 8) {
                    int v = ((rgb[p.ordinal()] >> sh) & 255) + ((c >> sh) & 255) - ((p.base() >> sh) & 255);
                    out |= Math.max(0, Math.min(255, v)) << sh;
                }
                return (argb & 0xFF000000) | out;
            }
        }
        return argb;
    }

    private static final Map<String, String[]> WORDS = Map.ofEntries(
        Map.entry("Sozlamalar", new String[] {"Settings", "Настройки"}),
        Map.entry("Ko'rinish", new String[] {"Layout", "Вид"}),
        Map.entry("Ustunlar", new String[] {"Columns", "Колонки"}),
        Map.entry("Yon panel", new String[] {"Sidebar", "Боковая панель"}),
        Map.entry("Plitkalar", new String[] {"Tiles", "Плитки"}),
        Map.entry("Animatsiya", new String[] {"Animation", "Анимация"}),
        Map.entry("Siljish", new String[] {"Slide", "Сдвиг"}),
        Map.entry("Tushish", new String[] {"Drop", "Падение"}),
        Map.entry("Paydo bo'lish", new String[] {"Fade", "Проявление"}),
        Map.entry("Kattalashish", new String[] {"Zoom", "Увеличение"}),
        Map.entry("Yo'q", new String[] {"None", "Нет"}),
        Map.entry("Til", new String[] {"Language", "Язык"}),
        Map.entry("Fon rasmi", new String[] {"Background image", "Фоновая картинка"}),
        Map.entry("Rang qismi", new String[] {"Colour part", "Часть цвета"}),
        Map.entry("Asosiy rang", new String[] {"Accent", "Основной цвет"}),
        Map.entry("Panel rangi", new String[] {"Panel", "Цвет панели"}),
        Map.entry("Orqa fon", new String[] {"Backdrop", "Задний фон"}),
        Map.entry("Matn rangi", new String[] {"Text", "Цвет текста"}),
        Map.entry("Tayyor rang", new String[] {"Preset", "Готовый цвет"}),
        Map.entry("Standart ranglar", new String[] {"Default colours", "Стандартные цвета"}),
        Map.entry("Yopish", new String[] {"Close", "Закрыть"}),
        Map.entry("Orqaga", new String[] {"Back", "Назад"}),
        Map.entry("Qidirish", new String[] {"Search", "Поиск"}),
        Map.entry("Tugma", new String[] {"Key", "Клавиша"}),
        Map.entry("Yoqilgan", new String[] {"On", "Вкл"}),
        Map.entry("O'chiq", new String[] {"Off", "Выкл"}),
        Map.entry("Joylashuv", new String[] {"Position", "Позиция"}));

    public String tr(String s) {
        String[] t = lang == Lang.UZ ? null : WORDS.get(s);
        return t == null ? s : t[lang.ordinal() - 1];
    }

    public static Style load(Path file) {
        Style s = new Style();
        s.file = file;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file)) {
            p.load(r);
        } catch (IOException | IllegalArgumentException e) {
            return s;
        }
        s.layout = pick(Layout.values(), p.getProperty("layout"), s.layout);
        s.anim = pick(Anim.values(), p.getProperty("anim"), s.anim);
        s.lang = pick(Lang.values(), p.getProperty("lang"), s.lang);
        s.background = p.getProperty("background", "");
        for (Part part : Part.values()) {
            try {
                s.colour(part, Integer.parseInt(p.getProperty(part.name(), ""), 16));
            } catch (NumberFormatException ignored) {
                // keeps the default
            }
        }
        return s;
    }

    private static <E extends Enum<E>> E pick(E[] all, String name, E fallback) {
        for (E e : all) if (e.name().equals(name)) return e;
        return fallback;
    }

    public void save() {
        if (file == null) return;
        Properties p = new Properties();
        p.setProperty("layout", layout.name());
        p.setProperty("anim", anim.name());
        p.setProperty("lang", lang.name());
        p.setProperty("background", background);
        for (Part part : Part.values()) p.setProperty(part.name(), Integer.toHexString(colour(part)));
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (Writer w = Files.newBufferedWriter(file)) {
                p.store(w, "visudo menu");
            }
        } catch (IOException e) {
            System.err.println("visudo: menu style not saved: " + e);
        }
    }

    /** Picture names offered by the settings. */
    public List<String> backgrounds() {
        List<String> out = new ArrayList<>(List.of(""));
        if (file == null) return out;
        java.io.File[] found = file.toAbsolutePath().getParent().resolve("backgrounds").toFile().listFiles();
        if (found != null) for (java.io.File f : found) if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".png")) out.add(f.getName());
        java.util.Collections.sort(out);
        return out;
    }
}
