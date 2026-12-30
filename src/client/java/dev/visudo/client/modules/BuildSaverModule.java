package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.client.army.SchematicFile;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Binoni kub ichiga olib, visudo/schematics ga saqlaydi. Keyin uni istalgan dunyoda blueprint moduli bilan qurdirsa bo'ladi. */
public final class BuildSaverModule extends Module implements BoxModule, CardModule {
    private BlockPos a, b;
    private Level level;

    private final IntSetting up = add(new IntSetting("yuqoriga", "Kubni yuqoriga shuncha blok cho'zadi (manfiy: qisqartiradi).", 0, -32, 64));
    private final IntSetting down = add(new IntSetting("pastga", "Kubni pastga shuncha blok cho'zadi (poydevor uchun).", 0, -32, 32));
    private final IntSetting wide = add(new IntSetting("yon-tomonlarga", "Kubni to'rt tomonga shuncha blok kengaytiradi.", 0, -16, 32));

    public BuildSaverModule() {
        super("build-saver", "Uyni kub bilan tanlab, faylga saqlaydi. Istalgan dunyoda botlar uni qura oladi.", Category.WORLD);
        add(new ActionSetting("uyni-o'zi-topsin", "Qarab turgan binoni to'liq o'rab oladi.", this::detect));
        add(new ActionSetting("1-burchak", "Qarab turgan blok kubning birinchi burchagi bo'ladi.", () -> corner(true)));
        add(new ActionSetting("2-burchak", "Qarab turgan blok kubning ikkinchi burchagi bo'ladi.", () -> corner(false)));
        add(new ActionSetting("saqlash", "Kub ichidagi hamma narsani yangi faylga yozadi.", this::save));
        group("Kub o'lchami", up, down, wide);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    private void start() {
        level = Minecraft.getInstance().level;
        if (!isEnabled()) Modules.setEnabled(this, true);
    }

    private void detect() {
        BlockPos at = Aim.block().getBlockPos();
        BlockPos[] box = SchematicFile.detect(Minecraft.getInstance().level, at);
        if (box == null) throw new IllegalStateException("Bu tabiiy blok. Uyning devoriga qarang");
        a = box[0];
        b = box[1];
        up.reset();
        down.reset();
        wide.reset();
        start();
        Chat.info("Topildi: " + size());
    }

    private void corner(boolean first) {
        BlockPos at = Aim.block().getBlockPos();
        if (first) a = at;
        else b = at;
        if (a == null) a = at;
        if (b == null) b = at;
        start();
        Chat.info((first ? "1" : "2") + "-burchak belgilandi: " + size());
    }

    private BlockPos low() {
        return BlockPos.min(a, b).offset(-wide.get(), -down.get(), -wide.get());
    }

    private BlockPos high() {
        return BlockPos.max(a, b).offset(wide.get(), up.get(), wide.get());
    }

    private String size() {
        BlockPos d = high().subtract(low());
        return (d.getX() + 1) + " x " + (d.getY() + 1) + " x " + (d.getZ() + 1);
    }

    private void save() {
        Minecraft mc = Minecraft.getInstance();
        if (a == null || mc.level == null) throw new IllegalStateException("Avval uyni tanlang");
        if (mc.level != level) throw new IllegalStateException("Kub boshqa dunyoda belgilangan, qaytadan tanlang");
        BlockPos lo = low(), hi = high();
        if (lo.getX() > hi.getX() || lo.getY() > hi.getY() || lo.getZ() > hi.getZ()) throw new IllegalStateException("Kub juda kichrayib ketdi");
        IntegratedServer srv = mc.getSingleplayerServer();
        if (srv == null) {
            write(mc.level, lo, hi, "sandiqlar ichi serverda qoladi");
            return;
        }
        // yakka o'yinda server olamidan o'qiladi: sandiqlar ichi ham saqlanadi
        ServerLevel lv = srv.getLevel(mc.level.dimension());
        srv.execute(() -> write(lv, lo, hi, null));
    }

    private static void write(Level lv, BlockPos lo, BlockPos hi, String note) {
        try {
            String name = SchematicFile.freeName("uy");
            int n = SchematicFile.save(lv, lo, hi, name);
            Chat.info("Saqlandi: " + name + " (" + n + " blok). Qurish uchun blueprint modulini oching" + (note == null ? "" : "; " + note));
        } catch (IOException | RuntimeException e) {
            Chat.error("Saqlanmadi: " + e.getMessage());
        }
    }

    @Override
    public List<Frame> frames() {
        return a == null || Minecraft.getInstance().level != level ? List.of() : List.of(new Frame(low(), high(), 0xFF7CE38B, -1));
    }

    @Override
    public String corner() {
        return dev.visudo.core.Corners.TOP_LEFT;
    }

    @Override
    public String title() {
        return "Uyni saqlash";
    }

    @Override
    public List<dev.visudo.menu.HudCard.Row> rows() {
        return List.of(new dev.visudo.menu.HudCard.Row("Kub", a == null ? "tanlanmagan" : size(), 0));
    }
}
