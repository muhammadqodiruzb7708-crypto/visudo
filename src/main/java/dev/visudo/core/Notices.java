package dev.visudo.core;

import java.util.ArrayList;
import java.util.List;

/** Short messages shown on the player's own screen for a few seconds. Contains no game classes. */
public final class Notices {
    public record Line(String text, boolean error, long until) {
    }

    private static final int WRAP = 44, KEEP = 30;
    private static final long SHOW_MS = 8000;
    private static final List<Line> LINES = new ArrayList<>();

    private Notices() {
    }

    public static synchronized void add(String text, boolean error) {
        long until = System.currentTimeMillis() + SHOW_MS;
        String rest = text.strip();
        while (!rest.isEmpty()) {
            int cut = rest.length();
            if (cut > WRAP) {
                int space = rest.lastIndexOf(' ', WRAP);
                cut = space > 0 ? space : WRAP;
            }
            LINES.add(new Line(rest.substring(0, cut), error, until));
            rest = rest.substring(cut).strip();
        }
        while (LINES.size() > KEEP) LINES.remove(0);
    }

    /** The lines still to be shown, oldest first, at most {@code max} of the newest. */
    public static synchronized List<Line> visible(int max) {
        long now = System.currentTimeMillis();
        LINES.removeIf(l -> l.until() <= now);
        return new ArrayList<>(LINES.subList(Math.max(0, LINES.size() - max), LINES.size()));
    }
}
