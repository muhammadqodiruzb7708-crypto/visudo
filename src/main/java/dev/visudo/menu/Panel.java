package dev.visudo.menu;

import java.util.ArrayList;
import java.util.List;

/**
 * Base for the touch friendly screens: big buttons, scrolling by wheel or by dragging, and a click only when the
 * finger did not move. Subclasses draw and register their buttons in {@link #paint}.
 */
abstract class Panel {
    static final int BG = 0xF412111F, CARD = 0xF41D1C33, ON = 0xFF7468FF, TEXT = 0xFFEFEFF7, DIM = 0xFFA6A6BC, SCRIM = 0xD0050410;

    private record Button(double x, double y, double w, double h, Runnable action) {
    }

    private final List<Button> buttons = new ArrayList<>();
    private double downX, downY, lastY, top, bottom;
    private boolean pressed, dragged;
    double scroll, maxScroll, mouseX, mouseY;

    abstract void paint(Gfx g, double w, double h);

    final void draw(Gfx g, double w, double h) {
        buttons.clear();
        top = 0;
        bottom = h;
        g.layer(0);
        g.scrim(w, h, SCRIM, SCRIM);
        paint(g, w, h);
        scroll = Math.max(0, Math.min(maxScroll, scroll));
    }

    /** Limits the following buttons and drawings to a band of the screen, until {@link #endList}. */
    final void list(Gfx g, double x, double y, double w, double h, double contentHeight) {
        maxScroll = Math.max(0, contentHeight - h);
        scroll = Math.min(scroll, maxScroll);
        top = y;
        bottom = y + h;
        g.clip(x, y, w, h);
    }

    final void endList(Gfx g, double h) {
        g.unclip();
        top = 0;
        bottom = h;
    }

    final void button(Gfx g, double x, double y, double w, double h, String label, int fill, Runnable action) {
        g.round(x, y, w, h, 10, fill);
        if (!label.isEmpty()) g.text(label, x + 12, y + h / 2, 14, TEXT, false);
        area(x, y, w, h, action);
    }

    final void area(double x, double y, double w, double h, Runnable action) {
        double y0 = Math.max(y, top), y1 = Math.min(y + h, bottom);
        if (y1 > y0) buttons.add(new Button(x, y0, w, y1 - y0, action));
    }

    void moved(double x, double y) {
        mouseX = x;
        mouseY = y;
        if (!pressed) return;
        if (Math.abs(x - downX) + Math.abs(y - downY) > 8) dragged = true;
        if (dragged) scroll = Math.max(0, Math.min(maxScroll, scroll + lastY - y));
        lastY = y;
    }

    void down(double x, double y) {
        pressed = true;
        dragged = false;
        downX = x;
        downY = y;
        lastY = y;
    }

    void up(double x, double y) {
        boolean click = pressed && !dragged;
        pressed = false;
        if (!click) return;
        for (int i = buttons.size() - 1; i >= 0; i--) { // the last drawn is on top
            Button b = buttons.get(i);
            if (x >= b.x && x < b.x + b.w && y >= b.y && y < b.y + b.h) {
                b.action.run();
                return;
            }
        }
    }

    void wheel(double amount) {
        scroll = Math.max(0, Math.min(maxScroll, scroll - amount * 40));
    }
}
