package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.Module;
import dev.visudo.core.route.Portal;
import dev.visudo.core.route.PortalBook;
import dev.visudo.core.route.PortalRouter;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/**
 * Siz o'tgan Nether portallarini eslab qoladi va manzilga eng tez yo'lni ko'rsatadi
 * (manzil: {@code /visudo portal <x> <z>}). O'zi yurmaydi.
 */
public final class PortalRouterModule extends Module {
    private static final PortalBook BOOK = new PortalBook();
    /** Ro'yxat o'zgarganda faylga yozish uchun (VisudoClient o'rnatadi). */
    public static Runnable onBookChanged = () -> {
    };

    private final BoolSetting card = add(new BoolSetting("card", "Yo'l kartasini ko'rsatadi.", true));
    private boolean targetSet, targetNether;
    private int targetX, targetZ, timer, arriving;
    private PortalRouter.Route route;
    private Portal lastInPortal;
    private int sincePortal;

    public PortalRouterModule() {
        super("portal-router", "Portallarni eslab, Nether orqali eng tez yo'lni hisoblaydi (/visudo portal x z).", Category.WORLD);
    }

    public static PortalBook book() {
        return BOOK;
    }

    public boolean showCard() {
        return card.get() && targetSet;
    }

    public PortalRouter.Route route() {
        return route;
    }

    public void target(boolean nether, int x, int z) {
        targetSet = true;
        targetNether = nether;
        targetX = x;
        targetZ = z;
        timer = 0;
        route = null;
    }

    public void clearTarget() {
        targetSet = false;
        route = null;
    }

    @Override
    protected void onEnable() {
        timer = 0;
        lastInPortal = null;
        arriving = 0;
    }

    @Override
    protected void onDisable() {
        route = null;
        lastInPortal = null;
    }

    private static boolean inPortal(ClientLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.NETHER_PORTAL) || level.getBlockState(pos.above()).is(Blocks.NETHER_PORTAL);
    }

    private static void remember(Portal p) {
        if (BOOK.add(p)) {
            onBookChanged.run();
            Chat.info("portal eslab qolindi: " + (p.nether() ? "Nether " : "Overworld ") + p.x() + " " + p.y() + " " + p.z());
        }
    }

    /** Portal orqali o'lcham almashganini sezadi va ikkala tomonni ham yozib qo'yadi. */
    private void watch(LocalPlayer p, ClientLevel level, boolean nether) {
        BlockPos pos = p.blockPosition();
        boolean in = inPortal(level, pos);
        if (lastInPortal != null && lastInPortal.nether() != nether) {
            if (sincePortal <= 40) {
                remember(lastInPortal);
                arriving = 100;
            }
            lastInPortal = null;
        }
        if (arriving > 0) {
            arriving--;
            if (in) {
                remember(new Portal(nether, pos.getX(), pos.getY(), pos.getZ()));
                arriving = 0;
            }
        }
        if (in) {
            lastInPortal = new Portal(nether, pos.getX(), pos.getY(), pos.getZ());
            sincePortal = 0;
        } else {
            sincePortal++;
        }
    }

    private static int obsidian(LocalPlayer p) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.OBSIDIAN)) n += s.getCount();
        }
        return n;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null) return;
        boolean nether = level.dimension() == Level.NETHER;
        if (!nether && level.dimension() != Level.OVERWORLD) {
            route = null;
            lastInPortal = null;
            return;
        }
        watch(p, level, nether);
        if (!targetSet || --timer > 0) return;
        timer = 20;
        route = PortalRouter.find(nether, p.getBlockX(), p.getBlockZ(), targetNether, targetX, targetZ, BOOK.all(), obsidian(p));
    }

    /** Bitta qadamning o'qiladigan ko'rinishi. */
    public static String describe(PortalRouter.Step s) {
        String where = (s.nether() ? "Nether " : "OW ") + s.x() + ", " + s.z();
        return switch (s.kind()) {
            case WALK -> "Yuring → " + where;
            case PORTAL -> "Portaldan o'ting → " + where;
            case BUILD -> "Portal quring → " + where;
        };
    }

    public static String time(double seconds) {
        int s = (int) Math.round(seconds);
        return s < 60 ? s + " s" : s / 60 + " daq " + s % 60 + " s";
    }

    public List<HudCard.Row> rows() {
        List<HudCard.Row> rows = new ArrayList<>();
        if (route == null) {
            rows.add(new HudCard.Row("Yo'l", "hisoblanmoqda", 0));
            return rows;
        }
        if (route.steps().isEmpty()) {
            rows.add(new HudCard.Row("Yo'l", "yetib keldingiz", 0xFF8CF0A0));
            return rows;
        }
        for (int i = 0; i < Math.min(4, route.steps().size()); i++) {
            PortalRouter.Step s = route.steps().get(i);
            rows.add(new HudCard.Row((i + 1) + ". " + describe(s), time(s.seconds()), 0));
        }
        rows.add(new HudCard.Row("Jami", time(route.seconds()), 0xFF8CF0A0));
        if (route.obsidian() > 0) rows.add(new HudCard.Row("Obsidian kerak", String.valueOf(route.obsidian()), 0xFFB58CFF));
        return rows;
    }
}
