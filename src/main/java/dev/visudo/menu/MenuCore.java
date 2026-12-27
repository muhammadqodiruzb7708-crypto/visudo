package dev.visudo.menu;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Column menu: what the mouse and the keyboard do. Layout and drawing are in {@link MenuView}. */
public final class MenuCore extends MenuView {
    public MenuCore(Model model, State state) {
        super(model, state);
    }

    // =====================================================================================
    // mouse
    // =====================================================================================

    /** Sinov uchun: sahifa va undagi rang tanlagich ochiladi. */
    public void openColor(String column, int index) {
        openColor = column + "#" + index;
    }

    public void mouseMoved(double x, double y) {
        if (Math.abs(x - mouseX) > 0.5 || Math.abs(y - mouseY) > 0.5) {
            if (mouseX >= 0) keyboard = false;
        }
        mouseX = x;
        mouseY = y;
        if (dragOpt != null) drag(x);
    }

    private void drag(double x) {
        double t = clamp((x - dragX) / dragW, 0, 1);
        if (dragChannel >= 0) {
            hsv[dragChannel] = dragChannel == 0 ? t * 359.9 : t;
            dragOpt.setColor(Theme.rgb(hsv[0], hsv[1], hsv[2]));
            return;
        }
        double v = dragOpt.min() + t * (dragOpt.max() - dragOpt.min());
        dragValue = snap(dragOpt, v);
        if (!dragOpt.applyOnRelease() && dragValue != dragOpt.number()) dragOpt.setNumber(dragValue);
    }

    private static double snap(Model.Opt o, double v) {
        double step = o.step();
        if (step > 0) v = Math.round(v / step) * step;
        v = new BigDecimal(v).setScale(Math.max(0, o.decimals()), RoundingMode.HALF_UP).doubleValue();
        return Math.max(o.min(), Math.min(o.max(), v));
    }

    private void nudge(Model.Opt o, int direction) {
        double v = o.number() + direction * o.step();
        v = new BigDecimal(v).setScale(Math.max(0, o.decimals()), RoundingMode.HALF_UP).doubleValue();
        o.setNumber(v);
    }

    // ---- aniq qiymatni yozish ----

    private void edit(Model.Opt o) {
        editOpt = o;
        editText = "";
        searchFocused = false;
    }

    private void commit(boolean apply) {
        Model.Opt o = editOpt;
        editOpt = null;
        if (!apply || o == null || editText.isEmpty()) return;
        try {
            double v = Double.parseDouble(editText.replace(',', '.')) / (o.percent() ? 100 : 1);
            o.setNumber(clamp(new BigDecimal(v).setScale(Math.max(0, o.decimals()), RoundingMode.HALF_UP).doubleValue(), o.min(), o.max()));
        } catch (NumberFormatException e) {
            // yarim yozilgan son: eski qiymat qoladi
        }
    }

    private void reset() {
        if (st.page == null) return;
        if (st.page.equals(resetArmed) && lastMs - resetAt < 4000) {
            model.resetPage(st.page);
            resetArmed = null;
        } else {
            resetArmed = st.page;
            resetAt = lastMs;
        }
    }

    private void expand(Model.Mod m, int col) {
        st.expanded = m.id().equals(st.expanded) ? null : m.id();
        if (st.expanded == null || col < 0) return;
        // If the settings would open mostly below the visible part, bring the module towards the top.
        Model.Cat cat = cats().get(col);
        Lay l = lay(cat);
        int first = -1, last = -1;
        for (int i = 0; i < l.items.size(); i++) {
            if (l.items.get(i).mod == m) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0) return;
        double s = scrollTarget(cat, l);
        double bottom = l.top[last] + l.items.get(last).height;
        if (bottom > s + listMax) st.scroll.put(key(cat), clamp(Math.min(l.top[first], bottom - listMax), 0, maxScroll(l)));
    }

    public void mouseDown(double x, double y, int button) {
        mouseX = x;
        mouseY = y;
        keyboard = false;
        if (model.binding()) return;
        Hit hit = top(x, y);
        if (editOpt != null) commit(true);
        searchFocused = hit != null && hit.zone == Zone.SEARCH;
        if (hit == null) return;
        if (searchFocused) {
            if (button == 1 || (button == 0 && !st.query.isEmpty() && x > hit.x + hit.w - 30)) st.query = "";
            return;
        }
        Item it = hit.item;
        if (button == 2) {
            if (it != null && it.type == Type.MODULE) pendingBind = it.mod;
            return;
        }
        if (button != 0 && button != 1) return;

        switch (hit.zone) {
            case STRIP:
                st.strip = clamp(st.strip + hit.index * (lastColW + lastGap), 0, stripMax);
                break;
            case FILTER:
                st.onlyActive = !st.onlyActive;
                break;
            case TAB:
                go(model.tabPage(hit.index));
                break;
            case RESET:
                reset();
                break;
            case STAR:
                select(hit.col, it.key);
                it.mod.setFavorite(!it.mod.favorite());
                break;
            case SEGMENT:
                select(hit.col, it.key);
                if (button == 1) it.opt.reset();
                else it.opt.choose(it.opt.choices().get(hit.index));
                break;
            case VALUE:
                select(hit.col, it.key);
                if (button == 1) it.opt.reset();
                else edit(it.opt);
                break;
            case SWATCH:
                select(hit.col, it.key);
                if (button == 1) it.opt.reset();
                else openColor = it.key.equals(openColor) ? null : it.key;
                break;
            case CHANNEL:
                select(hit.col, it.key);
                dragOpt = it.opt;
                dragChannel = hit.index;
                dragX = hit.x + 3 + 6;
                dragW = Math.max(1, hit.w - 6 - 12);
                drag(x);
                break;
            case COLUMN_HEAD:
                toggleFold(hit.col);
                break;
            case MODULE:
                select(hit.col, it.key);
                if (it.type == Type.THEME) model.pickTheme(it.palette.id());
                else if (button == 0 || it.type == Type.SWITCH) it.mod.toggle();
                else expand(it.mod, hit.col);
                break;
            case GEAR:
                select(hit.col, it.key);
                expand(it.mod, hit.col);
                break;
            case SLIDER:
                select(hit.col, it.key);
                if (button == 1) {
                    it.opt.reset();
                } else {
                    dragOpt = it.opt;
                    dragChannel = -1;
                    dragX = hit.x + 3 + 8;
                    dragW = Math.max(1, hit.w - 6 - 16);
                    dragValue = it.opt.number();
                    drag(x);
                }
                break;
            case MINUS:
            case PLUS:
                select(hit.col, it.key);
                if (button == 1) it.opt.reset();
                else nudge(it.opt, hit.zone == Zone.PLUS ? 1 : -1);
                break;
            case OPT:
                select(hit.col, it.key);
                if (it.opt.kind() == Model.Kind.BOOL) {
                    if (button == 0) it.opt.flip();
                    else it.opt.reset();
                } else if (it.opt.kind() == Model.Kind.CHOICE) {
                    boolean back = button == 1 || x < hit.x + 40;
                    it.opt.cycle(back ? -1 : 1);
                } else if (it.opt.kind() == Model.Kind.ACTION) {
                    if (button == 0) press(it);
                } else if (button == 1) {
                    it.opt.reset();
                }
                break;
            case BIND:
                select(hit.col, it.key);
                pendingBind = it.mod;
                break;
            case ALL:
                go(hit.index == 1 ? null : "mod:" + it.mod.id());
                break;
            default:
                break;
        }
    }

    public void mouseUp(double x, double y, int button) {
        if (dragOpt != null) {
            if (dragChannel < 0 && dragOpt.applyOnRelease()) dragOpt.setNumber(dragValue);
            dragOpt = null;
            dragChannel = -1;
        }
        // Binding starts on release so the click that asked for it is not captured as the bind.
        if (pendingBind != null) {
            bindingMod = pendingBind;
            pendingBind = null;
            bindingMod.startBind(false);
        }
    }

    public void scroll(double x, double y, double amount) {
        scroll(x, y, 0, amount, false);
    }

    /** Mouse wheel. dx is the horizontal wheel; with shift the vertical wheel moves the columns sideways. */
    public void scroll(double x, double y, double dx, double dy, boolean shift) {
        mouseX = x;
        mouseY = y;
        if (dragOpt != null) return;
        double horizontal = dx != 0 ? dx : (shift ? dy : 0);
        if (horizontal != 0) {
            if (stripMode) st.strip = clamp(st.strip - horizontal * 90, 0, stripMax);
            return;
        }
        if (dy == 0) return;
        List<Model.Cat> cats = cats();
        for (int c = 0; c < columnRects.size() && c < cats.size(); c++) {
            double[] r = columnRects.get(c);
            if (x >= r[0] && x < r[0] + r[2] && y >= r[1] && y < r[1] + r[3]) {
                Model.Cat cat = cats.get(c);
                Lay l = lay(cat);
                double s = st.scroll.getOrDefault(key(cat), 0.0) - dy * 64;
                st.scroll.put(key(cat), clamp(s, 0, maxScroll(l)));
                return;
            }
        }
        if (stripMode) st.strip = clamp(st.strip - dy * 90, 0, stripMax);
    }

    // =====================================================================================
    // keyboard
    // =====================================================================================

    private void select(int col, String key) {
        selCol = col;
        selKey = key;
    }

    private void toggleFold(int col) {
        String name = key(cats().get(col));
        if (!st.folded.remove(name)) st.folded.add(name);
    }

    /** Selectable keys of a column, header first. */
    private List<String> keys(int col) {
        List<String> keys = new ArrayList<>();
        if (col < 0) {
            if (tabsVisible) {
                for (int i = 0; i < model.tabs().size(); i++) keys.add("tab:" + i);
            }
            keys.add("search");
            if (st.page == null || !st.page.equals("profiles")) keys.add("filter");
            return keys;
        }
        Model.Cat cat = cats().get(col);
        keys.add("head");
        if (!folded(cat)) {
            for (Item it : items(cat)) {
                if (it.selectable()) keys.add(it.key);
            }
        }
        return keys;
    }

    private Item selectedItem() {
        if (selCol < 0 || selCol >= cats().size()) return null;
        for (Item it : items(cats().get(selCol))) {
            if (it.selectable() && it.key.equals(selKey)) return it;
        }
        return null;
    }

    private void reveal() {
        if (selCol < 0) return;
        Model.Cat cat = cats().get(selCol);
        Lay l = lay(cat);
        double s = scrollTarget(cat, l);
        if (selKey.equals("head")) {
            s = 0;
        } else {
            int index = -1;
            for (int i = 0; i < l.items.size(); i++) {
                if (l.items.get(i).key.equals(selKey)) index = i;
            }
            if (index >= 0) {
                double top = l.top[index], bottom = top + l.items.get(index).height;
                if (index > 0 && l.items.get(index - 1).type == Type.GROUP) top = l.top[index - 1];
                if (top < s) s = top;
                else if (bottom > s + listMax) s = bottom - listMax;
            }
        }
        st.scroll.put(key(cat), clamp(s, 0, maxScroll(l)));
        if (stripMode) {
            double cx = lastMargin + selCol * (lastColW + lastGap);
            double lo = cx - lastMargin, hi = cx + lastColW + lastMargin;
            if (lo < st.strip) st.strip = lo;
            else if (hi > st.strip + width) st.strip = hi - width;
            st.strip = clamp(st.strip, 0, stripMax);
        }
    }

    private void move(int delta) {
        List<String> keys = keys(selCol);
        if (selCol < 0) {
            if (delta > 0) select(0, "head");
            return;
        }
        int i = keys.indexOf(selKey);
        if (i < 0) i = 0;
        else i += delta;
        if (i < 0) {
            select(-1, "search");
            return;
        }
        selKey = keys.get(Math.min(i, keys.size() - 1));
        reveal();
    }

    private void sideways(int delta) {
        if (selCol < 0) {
            List<String> keys = keys(-1);
            int i = Math.max(0, keys.indexOf(selKey));
            selKey = keys.get(Math.floorMod(i + delta, keys.size()));
            return;
        }
        int n = cats().size();
        List<String> from = keys(selCol);
        int row = Math.max(0, from.indexOf(selKey));
        selCol = Math.floorMod(selCol + delta, n);
        List<String> to = keys(selCol);
        selKey = to.get(Math.min(row, to.size() - 1));
        reveal();
    }

    private void activate() {
        if (selCol < 0) {
            if (selKey.equals("search")) searchFocused = true;
            else if (selKey.equals("filter")) {
                if (st.page == null) st.onlyActive = !st.onlyActive;
                else reset();
            } else if (selKey.startsWith("tab:")) {
                String was = selKey;
                go(model.tabPage(Integer.parseInt(selKey.substring(4))));
                select(-1, was);
            }
            return;
        }
        if (selKey.equals("head")) {
            toggleFold(selCol);
            return;
        }
        Item it = selectedItem();
        if (it == null) return;
        switch (it.type) {
            case MODULE:
                it.mod.toggle();
                break;
            case OPT:
                if (it.opt.kind() == Model.Kind.BOOL) it.opt.flip();
                else if (it.opt.kind() == Model.Kind.CHOICE) it.opt.cycle(1);
                else if (it.opt.kind() == Model.Kind.ACTION) press(it);
                else if (it.opt.kind() == Model.Kind.COLOR) openColor = it.key.equals(openColor) ? null : it.key;
                else if (it.opt.kind() == Model.Kind.NUMBER) edit(it.opt);
                break;
            case THEME:
                model.pickTheme(it.palette.id());
                break;
            case SWITCH:
                it.mod.toggle();
                break;
            case STAR:
                it.mod.setFavorite(!it.mod.favorite());
                break;
            case BACK:
                go(null);
                break;
            case BIND:
                bindingMod = it.mod;
                it.mod.startBind(true);
                break;
            case ALL:
                go("mod:" + it.mod.id());
                break;
            default:
                break;
        }
    }

    /** Moves to the first module that matches, used when the selection is not on a visible row. */
    private void selectFirstMatch() {
        List<Model.Cat> cats = cats();
        for (int c = 0; c < cats.size(); c++) {
            if (folded(cats.get(c))) continue;
            for (Item it : items(cats.get(c))) {
                if (it.type == Type.MODULE) {
                    select(c, it.key);
                    reveal();
                    return;
                }
            }
        }
    }

    public void key(int key, boolean ctrl) {
        if (model.binding()) return;
        if (editOpt != null) {
            if (key == K_ESC) commit(false);
            else if (key == K_ENTER || key == K_KP_ENTER || key == K_TAB) commit(true);
            else if (key == K_BACKSPACE && !editText.isEmpty()) editText = editText.substring(0, editText.length() - 1);
            return;
        }
        if (ctrl && key == K_F) {
            searchFocused = true;
            return;
        }
        switch (key) {
            case K_ESC:
                if (searchFocused) {
                    if (st.query.isEmpty()) searchFocused = false;
                    else st.query = "";
                } else if (!st.query.isEmpty()) {
                    st.query = "";
                } else if (st.page != null) {
                    String from = st.page;
                    go(null);
                    backTo(from);
                } else if (st.expanded != null) {
                    int cut = Math.max(selKey.indexOf('#'), selKey.indexOf('$'));
                    if (cut > 0) selKey = selKey.substring(0, cut);
                    st.expanded = null;
                } else {
                    model.close();
                }
                return;
            case K_BACKSPACE:
                if (!st.query.isEmpty() && searchFocused) {
                    st.query = ctrl ? "" : st.query.substring(0, st.query.length() - 1);
                }
                return;
            default:
                break;
        }

        if (key == K_UP || key == K_DOWN || key == K_LEFT || key == K_RIGHT || key == K_ENTER || key == K_KP_ENTER
            || key == K_TAB || key == K_DELETE) {
            keyboard = true;
        } else {
            return;
        }

        if (searchFocused) {
            searchFocused = false;
            if (key == K_UP || key == K_LEFT || key == K_RIGHT) {
                select(-1, "search");
                if (key != K_UP) sideways(key == K_LEFT ? -1 : 1);
                return;
            }
            selectFirstMatch();
            if (key == K_DOWN) return;
        }

        Item it = selectedItem();
        switch (key) {
            case K_UP:
                move(-1);
                break;
            case K_DOWN:
                move(1);
                break;
            case K_LEFT:
            case K_RIGHT: {
                int d = key == K_LEFT ? -1 : 1;
                if (it != null && it.type == Type.OPT && it.opt.kind() == Model.Kind.NUMBER) nudge(it.opt, d);
                else if (it != null && it.type == Type.OPT && it.opt.kind() == Model.Kind.CHOICE) it.opt.cycle(d);
                else sideways(d);
                break;
            }
            case K_TAB:
                if (it != null && it.mod != null && st.page == null) {
                    if (it.type != Type.MODULE) selKey = it.mod.id();
                    expand(it.mod, selCol);
                    reveal();
                }
                break;
            case K_DELETE:
                if (it != null && it.type == Type.OPT) it.opt.reset();
                break;
            default:
                activate();
                break;
        }
    }

    /** Modul sahifasidan qaytganda o'sha modul tanlangan turadi. */
    private void backTo(String page) {
        if (!page.startsWith("mod:")) return;
        String id = page.substring(4);
        for (int c = 0; c < cats().size(); c++) {
            for (Model.Mod m : cats().get(c).modules()) {
                if (!m.id().equals(id)) continue;
                select(c, id);
                reveal();
                return;
            }
        }
    }

    public void typed(String s) {
        if (model.binding() || s == null || s.isEmpty()) return;
        if (editOpt != null) {
            for (char c : s.toCharArray()) if ((c >= '0' && c <= '9' || c == '-' || c == '.' || c == ',') && editText.length() < 12) editText += c;
            return;
        }
        if (!searchFocused) {
            if (s.equals("/")) searchFocused = true;
            else if (s.equalsIgnoreCase("f") && st.page == null) {
                Hit h = top(mouseX, mouseY);
                Item it = keyboard ? selectedItem() : h == null ? null : h.item;
                if (it != null && it.mod != null) it.mod.setFavorite(!it.mod.favorite());
            }
            return;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 32 && c != 127 && st.query.length() < 40) st.query += c;
        }
        st.scroll.clear();
        st.strip = 0;
    }
}
