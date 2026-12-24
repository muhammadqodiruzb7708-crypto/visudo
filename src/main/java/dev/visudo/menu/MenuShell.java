package dev.visudo.menu;

/** Shows the chosen layout or the menu settings, and passes the input on to it. */
public final class MenuShell {
    private final Model model;
    private final Style style;
    private final MenuCore columns;
    private final GridMenu grid;
    private final StylePanel settings;
    private boolean inSettings, restart = true, primed;
    private long start;
    private double width, height;
    private Motion motion = Motion.STILL;

    public MenuShell(Model model, MenuCore.State state, Style style) {
        this.model = model;
        this.style = style;
        this.columns = new MenuCore(model, state);
        this.grid = new GridMenu(model, style);
        this.settings = new StylePanel(style, () -> restart = true, () -> {
            inSettings = false;
            restart = true;
        });
    }

    private boolean isColumns() {
        return style.layout == Style.Layout.COLUMNS;
    }

    private Panel panel() {
        return inSettings ? settings : isColumns() ? null : grid;
    }

    private boolean onButton(double x, double y) {
        return !inSettings && x >= width - 142 && x < width - 8 && y >= height - 46 && y < height - 8;
    }

    /** How the picture of the last {@link #draw} should be placed. */
    public Motion motion() {
        return motion;
    }

    public void draw(Gfx g, double w, double h, long timeMs) {
        width = w;
        height = h;
        if (restart) {
            start = timeMs;
            restart = false;
        }
        motion = Motion.at(style.anim, timeMs - start);
        Gfx themed = new ThemedGfx(g, style, w, h, 1);
        Panel p = panel();
        if (p == null) {
            // the column menu's own opening animation repaints every frame: start it in the past so it is already over
            if (!primed) columns.draw(new FrameCache(themed), w, h, timeMs - 10_000);
            primed = true;
            columns.draw(themed, w, h, timeMs);
        } else {
            p.draw(themed, w, h);
        }
        if (inSettings) return;
        themed.layer(2);
        themed.round(w - 142, h - 46, 134, 38, 19, Panel.ON);
        themed.icon(Icons.SLIDERS, w - 130, h - 36, 18, Panel.TEXT);
        themed.text("Sozlamalar", w - 106, h - 27, 13, Panel.TEXT, true);
    }

    public void mouseMoved(double x, double y) {
        Panel p = panel();
        if (p == null) columns.mouseMoved(x, y);
        else p.moved(x, y);
    }

    public void mouseDown(double x, double y, int button) {
        if (onButton(x, y)) {
            inSettings = true;
            restart = true;
            return;
        }
        Panel p = panel();
        if (p == null) columns.mouseDown(x, y, button);
        else p.down(x, y);
    }

    public void mouseUp(double x, double y, int button) {
        Panel p = panel();
        if (p == null) columns.mouseUp(x, y, button);
        else p.up(x, y);
    }

    public void scroll(double x, double y, double dx, double dy, boolean shift) {
        Panel p = panel();
        if (p == null) columns.scroll(x, y, dx, dy, shift);
        else p.wheel(dy);
    }

    public void key(int key, boolean ctrl) {
        Panel p = panel();
        if (p == null) {
            columns.key(key, ctrl);
        } else if (key == MenuCore.K_ESC) {
            if (inSettings) {
                inSettings = false;
                restart = true;
            } else if (!grid.back()) {
                model.close();
            }
        } else if (key == MenuCore.K_BACKSPACE && p == grid && !grid.query.isEmpty()) {
            grid.query = grid.query.substring(0, grid.query.length() - 1);
        }
    }

    public void typed(String s) {
        Panel p = panel();
        if (p == null) columns.typed(s);
        else if (p == grid) {
            grid.query += s;
            grid.scroll = 0;
        }
    }
}
