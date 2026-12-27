package dev.visudo.menu;

import dev.visudo.core.ActionSetting;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.ColorSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.ListSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Profiles;
import dev.visudo.core.Setting;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Shows the registered modules in the menu. Contains no Minecraft types. */
public final class ClientModel implements Model {
    private final Runnable closer;
    private Module bindTarget;
    static final String DESIGN = "design", PROFILES = "profiles";

    public ClientModel(Runnable closer) {
        this.closer = closer;
    }

    private List<Cat> main = List.of();
    private final Map<String, List<Cat>> pages = new HashMap<>();
    private int known = -1;

    /** Ko'rinishlar bir marta yasaladi: menyu ularni har kadrda ko'p marta so'raydi. */
    @Override
    public List<Cat> categories() {
        if (known == Modules.all().size()) return main;
        known = Modules.all().size();
        pages.clear();
        List<Cat> out = new ArrayList<>();
        for (Category c : Category.values()) {
            List<Module> modules = Modules.inCategory(c);
            if (modules.isEmpty()) continue;
            List<Mod> mods = new ArrayList<>();
            for (Module m : modules) mods.add(new ModView(this, m));
            out.add(new Column(c.title, mods, null, null, 0));
        }
        return main = List.copyOf(out);
    }

    private static final int ABOUT = 1, GALLERY = 2, SAMPLE = 4;

    private record Column(String name, List<Mod> modules, List<Opt> options, Mod owner, int flags) implements Cat {
        @Override
        public boolean gallery() {
            return (flags & GALLERY) != 0;
        }

        @Override
        public boolean about() {
            return (flags & ABOUT) != 0;
        }

        @Override
        public boolean sample() {
            return (flags & SAMPLE) != 0;
        }
    }

    @Override
    public List<Cat> page(String id) {
        categories();
        if (id.equals(PROFILES)) return profiles();
        return pages.computeIfAbsent(id, k -> k.equals(DESIGN) ? design() : k.startsWith("mod:") ? module(k.substring(4)) : List.of());
    }

    private static List<Opt> views(Module m, String group) {
        List<Opt> out = new ArrayList<>();
        for (Setting<?> s : m.settings()) if (s.group().equals(group)) out.add(new OptView(s));
        return out;
    }

    private List<Cat> design() {
        Design d = Design.get();
        if (d == null) return List.of();
        List<Cat> out = new ArrayList<>();
        out.add(new Column("Mavzular", List.of(), List.of(), null, GALLERY));
        for (String g : List.of(Design.COLORS, Design.SHAPE, Design.GAME, Design.MARKS, Design.AUTO)) out.add(new Column(g, List.of(), views(d, g), null, g.equals(Design.GAME) ? SAMPLE : 0));
        return out;
    }

    /** Bitta modul: birinchi ustunda o'zi haqida, keyin har bo'lim alohida ustun. */
    private List<Cat> module(String id) {
        for (Cat c : main) {
            for (Mod m : c.modules()) {
                if (!m.id().equals(id)) continue;
                Module real = ((ModView) m).m;
                List<Cat> out = new ArrayList<>();
                out.add(new Column(m.title(), List.of(), List.of(), m, ABOUT));
                List<String> order = new ArrayList<>(real.groups());
                if (real.settings().stream().anyMatch(s -> s.group().isEmpty())) order.add(0, "");
                for (String g : order) out.add(new Column(g.isEmpty() ? "Asosiy" : g, List.of(), views(real, g), m, 0));
                return out;
            }
        }
        return List.of();
    }

    // ---- profillar ----

    private static final List<String> NAMES = List.of("Profil", "Jang", "Qurilish", "Speedrun", "Sayohat", "Qo'shin", "Ferma", "Xotirjam");
    private int nameAt;
    private String sure = "";
    private long sureAt;

    /** Dasturdan yasalgan qator: tugma yoki tanlov. */
    private record Row(Kind kind, Supplier<String> label, String description, Supplier<String> now, List<String> choices, Consumer<String> choose, Runnable run) implements Opt {
        static Row button(Supplier<String> label, String description, Runnable run) {
            return new Row(Kind.ACTION, label, description, () -> "", List.of(), v -> { }, run);
        }

        @Override
        public String group() {
            return "";
        }

        @Override
        public String title() {
            return label.get();
        }

        @Override
        public String value() {
            return now.get();
        }

        @Override
        public boolean visible() {
            return true;
        }

        @Override
        public boolean bool() {
            return false;
        }

        @Override
        public void flip() {
        }

        @Override
        public void cycle(int direction) {
            choose.accept(choices.get(Math.floorMod(choices.indexOf(value()) + direction, choices.size())));
        }

        @Override
        public void press() {
            run.run();
        }

        @Override
        public double number() {
            return 0;
        }

        @Override
        public double min() {
            return 0;
        }

        @Override
        public double max() {
            return 0;
        }

        @Override
        public double step() {
            return 1;
        }

        @Override
        public int decimals() {
            return 0;
        }

        @Override
        public void setNumber(double v) {
        }

        @Override
        public boolean slider() {
            return false;
        }

        @Override
        public boolean applyOnRelease() {
            return false;
        }

        @Override
        public void reset() {
        }
    }

    /** O'chirish kabi ishlar ikki marta bosilganda bajariladi. */
    private boolean confirmed(String what) {
        long now = System.currentTimeMillis();
        boolean yes = sure.equals(what) && now - sureAt < 4000;
        sure = yes ? "" : what;
        sureAt = now;
        return yes;
    }

    private String ask(String what, String label, String question) {
        return sure.equals(what) && System.currentTimeMillis() - sureAt < 4000 ? question : label;
    }

    private List<Cat> profiles() {
        List<Cat> out = new ArrayList<>();
        List<Opt> make = new ArrayList<>();
        make.add(new Row(Kind.CHOICE, () -> "Nomi", "Yangi profilning nomi. Band bo'lsa, oxiriga raqam qo'shiladi", () -> NAMES.get(nameAt), NAMES, v -> nameAt = Math.max(0, NAMES.indexOf(v)), () -> { }));
        make.add(Row.button(() -> "Hozirgi holatni saqlash", "Yoqilgan modullar, hamma sozlama va dizayn bitta faylga yoziladi", () -> Profiles.save(Profiles.fresh(NAMES.get(nameAt)), Theme.chosen().id())));
        make.add(Row.button(() -> ask("reset", "Hammasini asl holatga", "Rostdanmi? Yana bosing"), "Hamma modulning hamma sozlamasini boshlang'ich qiymatga qaytaradi. Yoqilgan modullar va tugmalar o'zgarmaydi", () -> {
            if (!confirmed("reset")) return;
            for (Module m : Modules.all()) for (Setting<?> s : m.settings()) s.reset();
            if (Design.get() != null) Design.get().resetAll();
            Modules.notifyChanged();
        }));
        out.add(new Column("Yangi profil", List.of(), make, null, 0));
        for (Profiles.Info i : Profiles.list()) {
            List<Opt> o = new ArrayList<>();
            String n = i.name();
            o.add(Row.button(() -> "Yoqish", i.on() + " ta modul yoqilgan holat" + (i.theme().isEmpty() ? "" : ", mavzu: " + (i.theme().equals("maxsus") ? "Maxsus" : Theme.palette(i.theme()).title())), () -> Profiles.apply(n)));
            o.add(Row.button(() -> ask("over:" + n, "Ustiga saqlash", "Eskisi o'chadi. Yana bosing"), "Shu profilni hozirgi holat bilan almashtiradi", () -> {
                if (confirmed("over:" + n)) Profiles.save(n, Theme.chosen().id());
            }));
            o.add(Row.button(() -> ask("del:" + n, "O'chirish", "Rostdanmi? Yana bosing"), "Profil faylini o'chiradi", () -> {
                if (confirmed("del:" + n)) Profiles.delete(n);
            }));
            out.add(new Column(n, List.of(), o, null, 0));
        }
        return out;
    }

    // ---- sahifalar ----

    @Override
    public List<String> tabs() {
        return List.of("Modullar", "Dizayn", "Profillar");
    }

    @Override
    public String tabPage(int index) {
        return index == 1 ? DESIGN : index == 2 ? PROFILES : null;
    }

    @Override
    public List<Theme.Palette> themes() {
        List<Theme.Palette> out = new ArrayList<>(Theme.ALL);
        if (Design.get() != null && Design.get().palette().id().equals("maxsus")) out.add(0, Design.get().palette());
        return out;
    }

    @Override
    public String theme() {
        return Theme.chosen().id();
    }

    @Override
    public void pickTheme(String id) {
        if (Design.get() != null) Design.get().pick(id);
    }

    @Override
    public void resetPage(String id) {
        if (id.equals(DESIGN) && Design.get() != null) Design.get().resetAll();
        if (!id.startsWith("mod:")) return;
        Module m = Modules.get(id.substring(4));
        if (m != null) for (Setting<?> s : m.settings()) s.reset();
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
            for (Setting<?> s : m.settings()) if (s.group().isEmpty()) options.add(new OptView(s));
            for (String g : m.groups()) options.addAll(views(m, g));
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
            return m.favorite();
        }

        @Override
        public void setFavorite(boolean on) {
            m.favorite(on);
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
    }

    private static final class OptView implements Opt {
        private final Setting<?> s;
        private final List<String> labels;

        OptView(Setting<?> s) {
            this.s = s;
            labels = s instanceof ChoiceSetting c ? c.options.stream().map(Labels::value).toList() : List.of();
        }

        @Override
        public boolean matches(String q) {
            return title().toLowerCase(Locale.ROOT).contains(q) || s.name.toLowerCase(Locale.ROOT).contains(q);
        }

        @Override
        public int[] swatch(int index) {
            return s instanceof ChoiceSetting c ? c.swatch(index) : null;
        }

        @Override
        public Kind kind() {
            if (s instanceof BoolSetting) return Kind.BOOL;
            if (s instanceof ChoiceSetting || s instanceof ListSetting) return Kind.CHOICE;
            if (s instanceof ActionSetting) return Kind.ACTION;
            if (s instanceof ColorSetting) return Kind.COLOR;
            if (s instanceof IntSetting || s instanceof DoubleSetting) return Kind.NUMBER;
            return Kind.OTHER;
        }

        @Override
        public String group() {
            return s.group();
        }

        @Override
        public String title() {
            return Labels.title(s.name);
        }

        @Override
        public String description() {
            return s.description;
        }

        @Override
        public boolean visible() {
            return s.visible();
        }

        @Override
        public List<String> choices() {
            return labels;
        }

        @Override
        public void choose(String v) {
            if (s instanceof ChoiceSetting c && labels.contains(v)) c.set(c.options.get(labels.indexOf(v)));
        }

        @Override
        public int color() {
            return s instanceof ColorSetting c ? c.get() : 0;
        }

        @Override
        public void setColor(int argb) {
            if (s instanceof ColorSetting c) c.pick(argb);
        }

        @Override
        public boolean changed() {
            return !(s instanceof ActionSetting) && !(s instanceof ListSetting) && !(s instanceof ColorSetting) && s.changed();
        }

        @Override
        public String original() {
            if (!changed()) return "";
            if (s instanceof BoolSetting b) return b.defaultValue ? "yoqilgan" : "o'chiq";
            if (s instanceof DoubleSetting d) return d.percent() ? Math.round(d.defaultValue * 100) + "%" : MenuCore.format(d.defaultValue, 2);
            return Labels.value(String.valueOf(s.defaultValue));
        }

        @Override
        public boolean percent() {
            return s instanceof DoubleSetting d && d.percent();
        }

        @Override
        public double standard() {
            return s instanceof IntSetting i ? i.defaultValue : s instanceof DoubleSetting d ? d.defaultValue : Double.NaN;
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
            return s instanceof ListSetting l ? l.shown() : s instanceof ColorSetting c ? c.hex() : Labels.value(String.valueOf(s.get()));
        }

        @Override
        public void cycle(int direction) {
            if (s instanceof ChoiceSetting c) c.cycle(direction);
            else if (s instanceof ListSetting l) l.cycle(direction);
        }

        @Override
        public void press() {
            if (s instanceof ActionSetting a) a.run();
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
            return s instanceof DoubleSetting d && d.late();
        }

        @Override
        public void reset() {
            s.reset();
        }
    }
}
