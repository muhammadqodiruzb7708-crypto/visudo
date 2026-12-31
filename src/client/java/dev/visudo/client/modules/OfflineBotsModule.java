package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.client.net.NetSquad;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.block.Block;

/** Siz o'ynayotgan serverga offline akkaunt bilan oddiy o'yinchidek kiradigan botlar. Serverda mod bo'lishi shart emas. */
public final class OfflineBotsModule extends Module implements CardModule {
    private final IntSetting count = add(new IntSetting("soni", "Nechta bot kiradi. Ular birin-ketin, 5 soniyada bittadan kiradi.", 2, 1, NetSquad.MAX));
    private final ChoiceSetting names = add(new ChoiceSetting("ismi", "Botlar shu ism va raqam bilan kiradi.", "Visudo", "Visudo", "Askar", "Ishchi", "Yordamchi", "Bot"));
    private final BoolSetting guard = add(new BoolSetting("himoya", "Yaqin kelgan yovuz moblarni uradi. O'yinchilarga hech qachon hujum qilmaydi.", true));
    private final BoolSetting allowed = add(new BoolSetting("ruxsatim-bor",
        "Server sizniki yoki egasi botlarga ruxsat bergan. Uy tarmog'idagi serverga kerak emas.", false));

    public OfflineBotsModule() {
        super("offline-bots", "Offline akkauntli botlar: siz turgan serverga oddiy o'yinchidek kiradi, mod shart emas (server online-mode=false bo'lsin).", Category.AUTOPILOT);
        add(new ActionSetting("ismlar", "Har bir botga ism yozing. Botlar qayta yoqilganda qo'llanadi.", this::askNames));
        add(new ActionSetting("ortimdan-yurish", "Hammasi ortingizdan yuradi.", () -> {
            NetSquad.follow();
            Chat.info("Botlar ortingizdan yuradi");
        }));
        add(new ActionSetting("qaragan-joyga-yurish", "Qarab turgan joyingizga boradi va shu yerni qo'riqlaydi.", () -> {
            NetSquad.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(Aim.spot()));
            Chat.info("Botlar belgilangan joyga boradi");
        }));
        add(new ActionSetting("patrul", "Siz turgan joy bilan qarab turgan joyingiz orasida borib-keladi.", () -> {
            NetSquad.patrol(Minecraft.getInstance().player.position(), net.minecraft.world.phys.Vec3.atBottomCenterOf(Aim.spot()));
            Chat.info("Botlar patrul qiladi");
        }));
        add(new ActionSetting("dehqonchilik", "Qarab turgan dalangizdagi pishgan ekinlarni yig'ib, qayta ekadi.", () -> {
            NetSquad.farm(net.minecraft.world.phys.Vec3.atBottomCenterOf(Aim.spot()));
            Chat.info("Botlar dalada ishlaydi");
        }));
        add(new ActionSetting("shu-yerda-turish", "Hammasi turgan joyida qoladi.", () -> {
            NetSquad.stay();
            Chat.info("Botlar shu yerda turadi");
        }));
        add(new ActionSetting("qaragan-blokni-yig'ish", "Siz qarab turgan blokdan (daraxt, tosh, ruda) atrofdagi hammasini yig'adi.", () -> {
            Block b = Minecraft.getInstance().level.getBlockState(Aim.block().getBlockPos()).getBlock();
            NetSquad.gather(b);
            Chat.info("Botlar yig'adi: " + b.getName().getString());
        }));
        add(new ActionSetting("narsalarni-berish", "Yig'gan narsalarini oldingizga tashlaydi (asbob va ovqatdan tashqari).", () -> {
            NetSquad.give();
            Chat.info("Botlar narsalarni olib keladi");
        }));
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    @Override
    protected void onEnable() {
        if (Minecraft.getInstance().player == null) throw new IllegalStateException("Avval serverga kiring");
        if (!allowed.get() && !NetSquad.local() && !Minecraft.getInstance().isLocalServer()) {
            throw new IllegalStateException("Avval \"Ruxsatim bor\" ni yoqing: server sizniki bo'lsin yoki egasi botlarga ruxsat bergan bo'lsin");
        }
        NetSquad.start(names.get());
        if (dev.visudo.core.BotNames.offline().isEmpty()) askNames();
        Chat.info("Botlar kirmoqda: " + count.get() + " ta");
    }

    private void askNames() {
        Minecraft.getInstance().setScreen(new dev.visudo.client.gui.BotNameScreen(count.get(),
            dev.visudo.core.BotNames.offline(), dev.visudo.core.BotNames::setOffline));
    }

    @Override
    protected void onTick() {
        // ismlar yozilayotganda botlar kirmay turadi
        if (Minecraft.getInstance().screen instanceof dev.visudo.client.gui.BotNameScreen) return;
        NetSquad.guard(guard.get());
        NetSquad.tick(count.get());
    }

    @Override
    protected void onDisable() {
        NetSquad.stop();
    }

    @Override
    public String corner() {
        return dev.visudo.core.Corners.BOTTOM_LEFT;
    }

    @Override
    public String title() {
        return "Offline botlar";
    }

    @Override
    public List<HudCard.Row> rows() {
        List<HudCard.Row> out = new ArrayList<>();
        for (NetSquad.Row r : NetSquad.rows()) {
            if (out.size() >= 8) break;
            out.add(new HudCard.Row(r.name(), r.playing() ? r.health() + " jon, " + r.food() + " ovqat" : r.label(), r.playing() && r.health() < 7 ? 0xFFFF7A7A : 0));
        }
        return out;
    }
}
