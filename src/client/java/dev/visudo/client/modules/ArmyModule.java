package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.client.army.ClientArmy;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import net.minecraft.client.Minecraft;

/**
 * A small army of your own: soldiers, archers and workers that follow orders from a web page, from the wand (a stick
 * by default) and from /visudo army commands. Works in singleplayer and in a world you opened to LAN.
 */
public final class ArmyModule extends Module {
    private static ArmyModule instance;

    private final BoolSetting web = add(new BoolSetting("web", "Veb boshqaruv panelini ochadi (faqat shu kompyuterdan, kalit bilan).", true));
    private final IntSetting port = add(new IntSetting("port", "Veb panel porti (band bo'lsa keyingisi olinadi).", 8765, 1024, 65000));
    private final BoolSetting lan = add(new BoolSetting("lan", "Panelni tarmoqdagi boshqa qurilmalarga (telefon) ham ochadi. Kalit baribir kerak.", false));
    private final ChoiceSetting wand = add(new ChoiceSetting("wand", "Buyruq tayoqchasi: qo'lda tutib o'ng tugma bilan boshqarasiz.", "stick", "stick", "blaze_rod", "bone", "feather", "off"));
    private final BoolSetting quiet = add(new BoolSetting("quiet", "Birliklarning o'yinga kirish va yutuq xabarlarini chatdan yashiradi.", true));
    private final IntSetting maxUnits = add(new IntSetting("max-units", "Eng ko'p birlik soni.", 24, 1, 64));
    private final ChoiceSetting supply = add(new ChoiceSetting("supply", "Qurilish materiali: inventardan olinadi yoki cheksiz.", "inventory", "inventory", "unlimited"));

    private boolean pendingOff;

    public ArmyModule() {
        super("army", "Armiya: askar, o'qchi va ishchilar. Veb panel, tayoqcha va /visudo army buyruqlari bilan boshqariladi.", Category.AUTOPILOT);
        instance = this;
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public static boolean webOn() {
        return instance == null || instance.web.get();
    }

    public static int port() {
        return instance == null ? 8765 : instance.port.get();
    }

    public static boolean lan() {
        return instance != null && instance.lan.get();
    }

    public static String wandName() {
        return instance == null ? "stick" : instance.wand.get();
    }

    public static boolean quiet() {
        return instance == null || instance.quiet.get();
    }

    public static int maxUnits() {
        return instance == null ? 24 : instance.maxUnits.get();
    }

    public static boolean unlimitedSupply() {
        return instance != null && instance.supply.get().equals("unlimited");
    }

    public static ArmyModule get() {
        return instance;
    }

    @Override
    protected void onEnable() {
        pendingOff = false;
        String err = ClientArmy.start(Minecraft.getInstance());
        if (err != null) {
            Chat.info(err);
            pendingOff = true;
            return;
        }
        if (!ClientArmy.isRemote()) Chat.info("Armiya yoqildi. Birlik yaratish: /visudo army spawn soldier 3 yoki veb panel orqali.");
    }

    @Override
    protected void onDisable() {
        ClientArmy.stop();
    }

    @Override
    protected void onTick() {
        if (pendingOff || !ClientArmy.active()) {
            pendingOff = false;
            Modules.setEnabled(this, false);
        }
    }
}
