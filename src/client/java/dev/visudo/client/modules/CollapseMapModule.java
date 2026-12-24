package dev.visudo.client.modules;

import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.physics.Collapse;
import dev.visudo.menu.HudCard;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Atrofdagi qum, shag'al, sandon va havzachalarni tekshiradi: qaragan blokingizni sindirsangiz nechta blok
 * qulashini va eng katta qulashni qaysi blok berishini ko'rsatadi. Hech narsa sindirmaydi.
 */
public final class CollapseMapModule extends Module {
    private static final int HALF = 8, DOWN = 6, UP = 12;

    private final IntSetting minimum = add(new IntSetting("minimum", "Eng zaif blok belgilanishi uchun kamida shuncha blok qulashi kerak.", 2, 1, 50));
    private final BoolSetting mark = add(new BoolSetting("mark", "Eng zaif blokni ekranda belgilaydi.", true));
    private final BoolSetting card = add(new BoolSetting("card", "Kartani ko'rsatadi.", true));
    private BlockPos weakest;
    private int weakestFalls, lookingFalls, timer;

    public CollapseMapModule() {
        super("collapse-map", "Qaysi blok sindirilsa qum/shag'al/havzacha qulashini oldindan hisoblaydi.", Category.WORLD);
    }

    public boolean showMark() {
        return mark.get();
    }

    public boolean showCard() {
        return card.get();
    }

    public BlockPos weakest() {
        return weakest;
    }

    public int weakestFalls() {
        return weakestFalls;
    }

    public int lookingFalls() {
        return lookingFalls;
    }

    @Override
    protected void onEnable() {
        timer = 0;
    }

    @Override
    protected void onDisable() {
        weakest = null;
        weakestFalls = lookingFalls = 0;
    }

    private static byte type(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof ScaffoldingBlock) return Collapse.SCAFFOLD;
        if (s.getBlock() instanceof FallingBlock) return Collapse.GRAVITY;
        // O'yin qoidasi: havo, olov, suyuqlik va almashtirsa bo'ladigan bloklar ustidagi qum tushadi.
        return FallingBlock.isFree(s) ? Collapse.AIR : Collapse.SOLID;
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = 10;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        weakest = null;
        weakestFalls = lookingFalls = 0;
        if (p == null || level == null) return;
        BlockPos base = p.blockPosition().offset(-HALF, -DOWN, -HALF);
        Collapse grid = new Collapse(2 * HALF + 1, DOWN + UP, 2 * HALF + 1);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        boolean loose = false;
        for (int x = 0; x < grid.sx; x++) {
            for (int y = 0; y < grid.sy; y++) {
                for (int z = 0; z < grid.sz; z++) {
                    byte t = type(level, pos.setWithOffset(base, x, y, z));
                    grid.set(x, y, z, t);
                    loose |= t == Collapse.GRAVITY || t == Collapse.SCAFFOLD;
                }
            }
        }
        if (!loose) return;
        for (int x = 0; x < grid.sx; x++) {
            for (int y = 0; y < grid.sy - 1; y++) {
                for (int z = 0; z < grid.sz; z++) {
                    // Faqat ustida yoki yonida bo'shashgan blok turgan bloklar nomzod.
                    if (grid.get(x, y, z) == Collapse.AIR || !holds(grid, x, y, z)) continue;
                    int n = grid.falls(x, y, z);
                    if (n >= minimum.get() && n > weakestFalls) {
                        weakestFalls = n;
                        weakest = base.offset(x, y, z);
                    }
                }
            }
        }
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockPos at = hit.getBlockPos().subtract(base);
            if (at.getX() >= 0 && at.getX() < grid.sx && at.getY() >= 0 && at.getY() < grid.sy && at.getZ() >= 0 && at.getZ() < grid.sz) {
                lookingFalls = grid.falls(at.getX(), at.getY(), at.getZ());
            }
        }
    }

    private static boolean holds(Collapse g, int x, int y, int z) {
        byte above = g.get(x, y + 1, z);
        return above == Collapse.GRAVITY || above == Collapse.SCAFFOLD || g.get(x, y, z) == Collapse.SCAFFOLD;
    }

    public List<HudCard.Row> rows() {
        String here = lookingFalls == 0 ? "xavfsiz" : lookingFalls + " blok qulaydi";
        String best = weakest == null ? "yo'q" : weakestFalls + " blok (" + weakest.getX() + " " + weakest.getY() + " " + weakest.getZ() + ")";
        return List.of(new HudCard.Row("Qarab turgan blok", here, lookingFalls > 0 ? 0xFFFF6B6B : 0xFF8CF0A0),
            new HudCard.Row("Eng zaif", best, weakest == null ? 0 : 0xFFFFD84A));
    }
}
