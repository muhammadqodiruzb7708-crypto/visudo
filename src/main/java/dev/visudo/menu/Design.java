package dev.visudo.menu;

import dev.visudo.core.ActionSetting;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.ColorSetting;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Notices;
import dev.visudo.core.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Dizayn sozlamalari. Menyuning "Dizayn" sahifasi shu yerdagi bo'limlardan yig'iladi; ustunlarda modul bo'lib ko'rinmaydi.
 * Rangni qo'lda o'zgartirsangiz mavzu o'zi "Maxsus" bo'ladi, tayyor mavzuni tanlasangiz ranglar undan olinadi.
 */
public final class Design extends Module {
    public static final String NAME = "design";
    public static final String COLORS = "Ranglar", SHAPE = "Menyu", GAME = "O'yin ekrani", AUTO = "Avtomatik mavzu", MARKS = "Belgilar rangi";
    private static final String CUSTOM = "maxsus";

    private static String[] ids(boolean custom) {
        List<String> out = new ArrayList<>();
        for (Theme.Palette p : Theme.ALL) out.add(p.id());
        if (custom) out.add(CUSTOM);
        return out.toArray(new String[0]);
    }

    private static String[] titles() {
        return Theme.ALL.stream().map(Theme.Palette::title).toArray(String[]::new);
    }

    private final ChoiceSetting theme = add(new ChoiceSetting("mavzu", "Ranglar to'plami", "visudo", ids(true)));
    private final ColorSetting panel = color("fon", "Oynalarning foni. Och rang tanlansa, menyu yorug' mavzuga o'tadi", Theme.VISUDO.panelTop());
    private final ColorSetting hi = color("urg'u", "Yoqilgan narsalar, chiziqlar va belgilar rangi", Theme.VISUDO.hi());
    private final ColorSetting lo = color("urg'u-soyasi", "Urg'u gradientining ikkinchi uchi", Theme.VISUDO.lo());
    private final ColorSetting second = color("qo'shimcha", "Kompas, xarita va ikkinchi darajali belgilar", Theme.VISUDO.second());
    private final ActionSetting random = add(new ActionSetting("tasodifiy-ranglar", "Bir-biriga mos ranglarni o'zi tanlaydi. Yoqmasa yana bosing", this::shuffle));
    private final ActionSetting copy = add(new ActionSetting("kodni-nusxalash", "Hozirgi ranglarni bitta qisqa kodga aylantiradi, uni do'stingizga yuboring", this::copy));
    private final ActionSetting paste = add(new ActionSetting("koddan-olish", "Nusxalangan mavzu kodini qo'llaydi", this::paste));

    private final ChoiceSetting backdrop = add(new ChoiceSetting("orqa-fon", "Menyu ochiqligida orqadagi o'yin qanday ko'rinadi", "Rangli", "Rangli", "Qora", "Ochiq"));
    private final DoubleSetting backdropAlpha = add(new DoubleSetting("fon-quyuqligi", "Orqa fon o'yinni qanchalik yopadi", 0.82, 0.2, 1).asPercent());
    private final DoubleSetting opacity = add(new DoubleSetting("oyna-quyuqligi", "Kichik qiymatda oynalar shishadek shaffof", 0.96, 0.4, 1).asPercent());
    private final DoubleSetting round = add(new DoubleSetting("burchaklar", "0% - o'tkir, 100% - odatdagi", 1, 0, 1.6).asPercent());
    private final DoubleSetting shadow = add(new DoubleSetting("soya", "Oynalar ostidagi soya kuchi", 1, 0, 2).asPercent());
    private final DoubleSetting density = add(new DoubleSetting("qator-balandligi", "Kichik - ko'proq narsa sig'adi, katta - bosish oson", 1, 0.85, 1.25).asPercent());
    private final DoubleSetting scale = add(new DoubleSetting("menyu-o'lchami", "Butun menyuni kattalashtiradi yoki kichraytiradi", 1, 0.75, 1.5).asPercent().onRelease());
    private final DoubleSetting speed = add(new DoubleSetting("animatsiya-tezligi", "0% - animatsiyasiz", 1, 0, 2.5).asPercent());

    private final DoubleSetting hudOpacity = add(new DoubleSetting("karta-quyuqligi", "O'yin ekranidagi kartalar foni", 0.94, 0, 1).asPercent());
    private final DoubleSetting hudScale = add(new DoubleSetting("karta-o'lchami", "O'yin ekranidagi kartalar o'lchami", 1, 0.6, 1.8).asPercent());
    private final DoubleSetting hudRound = add(new DoubleSetting("karta-burchaklari", "0% - o'tkir, 100% - odatdagi", 1, 0, 1.6).asPercent());
    private final BoolSetting hudShadow = add(new BoolSetting("karta-soyasi", "Kartalar ostida yumshoq soya", true));

    private final ChoiceSetting auto = add(new ChoiceSetting("almashish", "Mavzu o'zi almashadi: olamga qarab yoki kun va tunga qarab", "O'chiq", "O'chiq", "Olam", "Kun-tun"));
    private final ChoiceSetting over = add(new ChoiceSetting("oddiy-olam", "Oddiy olamdagi mavzu", "O'rmon", titles()));
    private final ChoiceSetting nether = add(new ChoiceSetting("nether", "Netherdagi mavzu", "Olov", titles()));
    private final ChoiceSetting end = add(new ChoiceSetting("end", "Enddagi mavzu", "Ametist", titles()));
    private final ChoiceSetting day = add(new ChoiceSetting("kunduzi", "Kunduzgi mavzu", "Tong", titles()));
    private final ChoiceSetting night = add(new ChoiceSetting("kechasi", "Tungi mavzu", "Tokio tuni", titles()));

    private final ColorSetting[] marks = {
        add(new ColorSetting("o'yinchilar", "Esp, chiziq va ism yozuvlarida o'yinchilar rangi", 0xB58CFF)),
        add(new ColorSetting("dushmanlar", "Yovuz moblar rangi", 0xFF5C5C)),
        add(new ColorSetting("hayvonlar", "Tinch hayvonlar rangi", 0x6BE08A)),
        add(new ColorSetting("buyumlar", "Yerdagi buyumlar rangi", 0xFFD84A)),
        add(new ColorSetting("qo'shin", "O'z botlaringiz rangi", 0x4FD1FF))};

    private static volatile Design instance;
    private Supplier<String> readClipboard = () -> "";
    private Consumer<String> writeClipboard = s -> { };
    private String dimension = "";
    private boolean dark;

    public Design() {
        super(NAME, "Menyu va o'yin ekranining ko'rinishi", Category.RENDER);
        group(COLORS, panel, hi, lo, second, random, copy, paste);
        group(SHAPE, backdrop, backdropAlpha, opacity, round, shadow, density, scale, speed);
        group(GAME, hudOpacity, hudScale, hudRound, hudShadow);
        group(AUTO, auto, over, nether, end, day, night);
        showIf(() -> !backdrop.get().equals("Ochiq"), backdropAlpha);
        showIf(() -> auto.get().equals("Olam"), over, nether, end);
        showIf(() -> auto.get().equals("Kun-tun"), day, night);
        group(MARKS, marks);
        instance = this;
    }

    private ColorSetting color(String name, String description, int rgb) {
        return add(new ColorSetting(name, description, rgb).onPick(() -> chosen(CUSTOM)));
    }

    /** Ekrandagi belgilar rangi: 0 - o'yinchi, 1 - dushman, 2 - hayvon, 3 - buyum, 4 - qo'shin. */
    public static int mark(int kind) {
        Design d = instance;
        return d == null || kind < 0 || kind >= d.marks.length ? 0xFFFFFFFF : d.marks[kind].get();
    }

    public static Design get() {
        return instance;
    }

    @Override
    public boolean internal() {
        return true;
    }

    public void clipboard(Supplier<String> read, Consumer<String> write) {
        readClipboard = read;
        writeClipboard = write;
    }

    /** O'yin har tikda aytib turadi: qaysi olam va tunmi. Avtomatik mavzu shunga qaraydi. */
    public void surroundings(String dimension, boolean dark) {
        this.dimension = dimension;
        this.dark = dark;
    }

    private void chosen(String id) {
        theme.set(id);
        if (!auto.get().equals("O'chiq")) auto.set("O'chiq");
    }

    /** Tayyor mavzuni tanlaydi. */
    public void pick(String id) {
        chosen(id);
        if (id.equals(CUSTOM)) return;
        Theme.Palette p = Theme.palette(id);
        colors(p.panelTop(), p.hi(), p.lo(), p.second());
    }

    private void colors(int a, int b, int c, int d) {
        panel.set(a | 0xFF000000);
        hi.set(b | 0xFF000000);
        lo.set(c | 0xFF000000);
        second.set(d | 0xFF000000);
    }

    private static Theme.Palette titled(String title) {
        for (Theme.Palette p : Theme.ALL) if (p.title().equals(title)) return p;
        return Theme.VISUDO;
    }

    /** Hozir amal qilishi kerak bo'lgan palitra. */
    public Theme.Palette palette() {
        if (auto.get().equals("Olam") && !dimension.isEmpty()) {
            return titled(dimension.equals("nether") ? nether.get() : dimension.equals("end") ? end.get() : over.get());
        }
        if (auto.get().equals("Kun-tun") && !dimension.isEmpty()) return titled(dark ? night.get() : day.get());
        return theme.get().equals(CUSTOM) ? Theme.custom(panel.get(), hi.get(), lo.get(), second.get()) : Theme.palette(theme.get());
    }

    /** Sozlamalarni mavzuga o'tkazadi. Har kadrda chaqirsa ham arzon. */
    public void apply(long timeMs) {
        Theme.Backdrop b = backdrop.get().equals("Qora") ? Theme.Backdrop.DIM : backdrop.get().equals("Ochiq") ? Theme.Backdrop.CLEAR : Theme.Backdrop.COLOR;
        Theme.set(new Theme.Look(opacity.get(), round.get(), shadow.get(), density.get(), scale.get(), speed.get(), b, backdropAlpha.get(), hudOpacity.get(), hudScale.get(), hudRound.get(), hudShadow.get()));
        Theme.set(palette(), timeMs);
    }

    private void shuffle() {
        int[] c = Theme.random(new Random());
        colors(c[0], c[1], c[2], c[3]);
        chosen(CUSTOM);
    }

    private void copy() {
        writeClipboard.accept(Theme.chosen().code());
        Notices.add("Mavzu kodi nusxalandi: " + Theme.chosen().code(), false);
    }

    private void paste() {
        int[] c = Theme.decode(readClipboard.get());
        if (c == null) throw new IllegalArgumentException("Nusxalangan matnda mavzu kodi yo'q (VT1- bilan boshlanadi)");
        for (Theme.Palette p : Theme.ALL) {
            if (p.panelTop() == c[0] && p.panelBottom() == c[1] && p.hi() == c[2] && p.lo() == c[3]) {
                pick(p.id());
                return;
            }
        }
        colors(c[0], c[2], c[3], c[4]);
        chosen(CUSTOM);
    }

    /** Hammasini asl holatiga qaytaradi. */
    public void resetAll() {
        for (Setting<?> s : settings()) s.reset();
        pick("visudo");
        Modules.notifyChanged();
    }
}
