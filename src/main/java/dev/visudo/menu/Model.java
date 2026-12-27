package dev.visudo.menu;

import java.util.List;

/** What the menu needs from the client. Kept free of Minecraft types so it can be tested. */
public interface Model {
    List<Cat> categories();

    List<String> tabs();

    void close();

    /** {@link #tabs} ichidagi yorliqning sahifasi (bosh sahifa uchun null). */
    default String tabPage(int index) {
        return null;
    }

    /** Dizayn sahifasidagi mavzular; tanlangani {@link #theme()}. */
    default List<Theme.Palette> themes() {
        return List.of();
    }

    default String theme() {
        return "";
    }

    default void pickTheme(String id) {
    }

    /** Sahifadagi hamma sozlamani asl holatiga qaytaradi. */
    default void resetPage(String id) {
    }

    /** True while the client is waiting for the user to press the new bind. */
    boolean binding();

    /**
     * Boshqa sahifalarning ustunlari: "design" - dizayn, "profiles" - saqlangan to'plamlar, "mod:&lt;nomi&gt;" - bitta modulning
     * hamma sozlamalari.
     */
    default List<Cat> page(String id) {
        return List.of();
    }

    interface Cat {
        String name();

        List<Mod> modules();

        /** Modul emas, sozlamalar ustuni bo'lsa - ro'yxati; aks holda null. */
        default List<Opt> options() {
            return null;
        }

        /** Shu ustun qaysi modulga tegishli (sozlamalar ustunida). */
        default Mod owner() {
            return null;
        }

        /** Mavzular galereyasi. */
        default boolean gallery() {
            return false;
        }

        /** Ustun tepasida modul haqida (tavsif, yoqish, tugma) turadi. */
        default boolean about() {
            return false;
        }

        /** Ustun tepasida HUD kartasining jonli namunasi turadi. */
        default boolean sample() {
            return false;
        }
    }

    interface Mod {
        String id();

        String title();

        String description();

        String[] aliases();

        boolean active();

        boolean favorite();

        default void setFavorite(boolean on) {
        }

        void toggle();

        List<Opt> options();

        String bindText();

        void startBind(boolean fromKeyboard);
    }

    enum Kind {BOOL, NUMBER, CHOICE, ACTION, COLOR, OTHER}

    interface Opt {
        Kind kind();

        String group();

        String title();

        String description();

        boolean visible();

        boolean bool();

        void flip();

        String value();

        void cycle(int direction);

        /** ACTION tugmasi bosildi. */
        default void press() {
        }

        /** CHOICE variantlari, tartibi bilan. */
        default List<String> choices() {
            return List.of();
        }

        default boolean matches(String query) {
            return title().toLowerCase(java.util.Locale.ROOT).contains(query);
        }

        /** Variant rang bo'lsa, uning ranglari (bir nechta bo'lsa gradient); aks holda null. */
        default int[] swatch(int index) {
            return null;
        }

        default void choose(String value) {
        }

        /** COLOR qiymati (ARGB). */
        default int color() {
            return 0;
        }

        default void setColor(int argb) {
        }

        /** Asl qiymatidan o'zgartirilganmi. */
        default boolean changed() {
            return false;
        }

        /** Asl qiymati yozuv ko'rinishida; ko'rsatishga arzimasa bo'sh. */
        default String original() {
            return "";
        }

        /** NUMBER ning asl qiymati (chiziqda belgi bo'lib turadi); noma'lum bo'lsa NaN. */
        default double standard() {
            return Double.NaN;
        }

        /** Ulush (0.82) foizda (82%) ko'rsatiladimi. */
        default boolean percent() {
            return false;
        }

        double number();

        double min();

        double max();

        double step();

        int decimals();

        void setNumber(double v);

        boolean slider();

        boolean applyOnRelease();

        void reset();
    }
}
