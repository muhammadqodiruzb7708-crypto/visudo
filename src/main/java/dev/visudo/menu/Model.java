package dev.visudo.menu;

import java.util.List;

/** What the menu needs from the client. Kept free of Minecraft types so it can be tested. */
public interface Model {
    List<Cat> categories();

    List<String> tabs();

    void openTab(int index);

    void close();

    /** True while the client is waiting for the user to press the new bind. */
    boolean binding();

    interface Cat {
        String name();

        List<Mod> modules();
    }

    interface Mod {
        String id();

        String title();

        String description();

        String[] aliases();

        boolean active();

        boolean favorite();

        void toggle();

        List<Opt> options();

        String bindText();

        void startBind(boolean fromKeyboard);

        void openSettings();
    }

    enum Kind {BOOL, NUMBER, CHOICE, OTHER}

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
