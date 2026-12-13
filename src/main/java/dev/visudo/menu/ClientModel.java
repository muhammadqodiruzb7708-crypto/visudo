package dev.visudo.menu;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shows the registered modules in the menu. Contains no Minecraft types. */
public final class ClientModel implements Model {
    private final Runnable closer;
    private Module bindTarget;

    public ClientModel(Runnable closer) {
        this.closer = closer;
    }

    @Override
    public List<Cat> categories() {
        List<Cat> out = new ArrayList<>();
        for (Category c : Category.values()) {
            List<Module> modules = Modules.inCategory(c);
            if (modules.isEmpty()) continue;
            List<Mod> mods = new ArrayList<>();
            for (Module m : modules) mods.add(new ModView(this, m));
            String title = c.title;
            out.add(new Cat() {
                @Override
                public String name() {
                    return title;
                }

                @Override
                public List<Mod> modules() {
                    return mods;
                }
            });
        }
        return out;
    }

    @Override
    public List<String> tabs() {
        return List.of("Asosiy");
    }

    @Override
    public void openTab(int index) {
    }

    @Override
    public void close() {
        closer.run();
    }

    @Override
    public boolean binding() {
        return bindTarget != null;
    }

    /**
     * Feeds a pressed key to the bind that is waiting for one. Esc, Backspace and Delete clear the bind; the menu key
     * (right Shift) is refused because it would toggle the module every time the menu opens. Returns true if the key was used.
     */
    public boolean pressKey(int key) {
        Module m = bindTarget;
        if (m == null) return false;
        if (key == KeyNames.RIGHT_SHIFT) return true;
        bindTarget = null;
        Modules.setKey(m, key == KeyNames.ESCAPE || key == KeyNames.BACKSPACE || key == KeyNames.DELETE ? -1 : key);
        return true;
    }

    /** "auto-eat" becomes "Auto Eat". */
    public static String pretty(String id) {
        StringBuilder b = new StringBuilder();
        boolean up = true;
        for (char ch : id.toCharArray()) {
            if (ch == '-' || ch == '_') {
                b.append(' ');
                up = true;
            } else {
                b.append(up ? Character.toUpperCase(ch) : ch);
                up = false;
            }
        }
        return b.toString();
    }

    private static final class ModView implements Mod {
        private final ClientModel owner;
        private final Module m;
        private final List<Opt> options = new ArrayList<>();

        ModView(ClientModel owner, Module m) {
            this.owner = owner;
            this.m = m;
            for (Setting<?> s : m.settings()) options.add(new OptView(s));
        }

        @Override
        public String id() {
            return m.name;
        }

        @Override
        public String title() {
            return pretty(m.name);
        }

        @Override
        public String description() {
            return m.description;
        }

        @Override
        public String[] aliases() {
            return new String[] {m.name.replace('-', ' ').toLowerCase(Locale.ROOT)};
        }

        @Override
        public boolean active() {
            return m.isEnabled();
        }

        @Override
        public boolean favorite() {
            return false;
        }

        @Override
        public void toggle() {
            Modules.toggle(m);
        }

        @Override
        public List<Opt> options() {
            return options;
        }

        @Override
        public String bindText() {
            return KeyNames.name(m.key());
        }

        @Override
        public void startBind(boolean fromKeyboard) {
            owner.bindTarget = m;
        }

        @Override
        public void openSettings() {
        }
    }

    private static final class OptView implements Opt {
        private final Setting<?> s;

        OptView(Setting<?> s) {
            this.s = s;
        }

        @Override
        public Kind kind() {
            if (s instanceof BoolSetting) return Kind.BOOL;
            if (s instanceof ChoiceSetting) return Kind.CHOICE;
            if (s instanceof IntSetting || s instanceof DoubleSetting) return Kind.NUMBER;
            return Kind.OTHER;
        }

        @Override
        public String group() {
            return "";
        }

        @Override
        public String title() {
            return ClientModel.pretty(s.name);
        }

        @Override
        public String description() {
            return s.description;
        }

        @Override
        public boolean visible() {
            return true;
        }

        @Override
        public boolean bool() {
            return s instanceof BoolSetting b && b.get();
        }

        @Override
        public void flip() {
            if (s instanceof BoolSetting b) b.set(!b.get());
        }

        @Override
        public String value() {
            return String.valueOf(s.get());
        }

        @Override
        public void cycle(int direction) {
            if (s instanceof ChoiceSetting c) c.cycle(direction);
        }

        @Override
        public double number() {
            if (s instanceof IntSetting i) return i.get();
            if (s instanceof DoubleSetting d) return d.get();
            return 0;
        }

        @Override
        public double min() {
            if (s instanceof IntSetting i) return i.min;
            if (s instanceof DoubleSetting d) return d.min;
            return 0;
        }

        @Override
        public double max() {
            if (s instanceof IntSetting i) return i.max;
            if (s instanceof DoubleSetting d) return d.max;
            return 0;
        }

        @Override
        public double step() {
            if (s instanceof IntSetting) return 1;
            if (s instanceof DoubleSetting d) return Math.max(0.01, Math.round((d.max - d.min) / 100.0 * 100.0) / 100.0);
            return 1;
        }

        @Override
        public int decimals() {
            return s instanceof DoubleSetting ? 2 : 0;
        }

        @Override
        public void setNumber(double v) {
            if (s instanceof IntSetting i) i.set((int) Math.round(Math.max(i.min, Math.min(i.max, v))));
            else if (s instanceof DoubleSetting d) d.set(Math.max(d.min, Math.min(d.max, v)));
        }

        @Override
        public boolean slider() {
            return true;
        }

        @Override
        public boolean applyOnRelease() {
            return false;
        }

        @Override
        public void reset() {
            s.reset();
        }
    }
}
