package dev.visudo.core;

/** The four screen corners a HUD card can sit in, and where a card of a given size goes. Contains no game classes. */
public final class Corners {
    public static final String TOP_LEFT = "Yuqori-chap";
    public static final String TOP_RIGHT = "Yuqori-o'ng";
    public static final String BOTTOM_LEFT = "Pastki-chap";
    public static final String BOTTOM_RIGHT = "Pastki-o'ng";
    public static final String[] ALL = {TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT};

    private Corners() {
    }

    /** 0..3 (top-left, top-right, bottom-left, bottom-right); unknown names count as top-left. */
    public static int index(String corner) {
        for (int i = 0; i < ALL.length; i++) if (ALL[i].equals(corner)) return i;
        return 0;
    }

    /**
     * Top-left pixel of a w x h card in a screen of sw x sh pixels. {@code offset} pushes the card away from its edge
     * (to stack several cards in one corner).
     */
    public static int[] place(String corner, int sw, int sh, int w, int h, int margin, int offset) {
        int i = index(corner);
        boolean right = i == 1 || i == 3, bottom = i >= 2;
        int x = right ? sw - w - margin : margin;
        int y = bottom ? sh - h - margin - offset : margin + offset;
        return new int[] {Math.max(0, x), Math.max(0, y)};
    }
}
