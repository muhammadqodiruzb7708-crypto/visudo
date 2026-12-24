package dev.visudo.client.modules;

import dev.visudo.core.Bearing;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.combat.ThreatMatrix;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Atrofdagi raqiblarni xavfiga qarab tartiblaydi, ikki tomondan qisilganingizni ogohlantiradi va eng bo'sh
 * yo'nalishni ko'rsatadi. Faqat ko'rsatadi: o'yinchini o'zi yurgizmaydi.
 */
public final class ThreatMatrixModule extends Module {
    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarni hisoblaydi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni hisoblaydi.", true));
    private final IntSetting range = add(new IntSetting("range", "Qidirish masofasi (blok).", 24, 8, 48));
    private final BoolSetting line = add(new BoolSetting("line", "Bo'sh yo'nalishni yerda chizadi.", true));
    private final BoolSetting card = add(new BoolSetting("card", "Kartani ko'rsatadi.", true));

    private final double[] path = new double[10 * 3];
    private int length, timer;
    private List<ThreatMatrix.Rated> ranked = List.of();
    private final Map<Integer, String> names = new HashMap<>();
    private ThreatMatrix.Escape escape;
    private boolean sandwiched;

    public ThreatMatrixModule() {
        super("threat-matrix", "Raqiblarni xavfiga qarab tartiblaydi va qisilishdan ogohlantiradi.", Category.COMBAT);
    }

    public List<ThreatMatrix.Rated> ranked() {
        return ranked;
    }

    public ThreatMatrix.Escape escape() {
        return escape;
    }

    public boolean sandwiched() {
        return sandwiched;
    }

    public boolean showCard() {
        return card.get();
    }

    public double[] path() {
        return path;
    }

    public int length() {
        return line.get() ? length : 0;
    }

    /** Eng xavfli raqib turgan katak (belgilash uchun) yoki null. */
    public BlockPos top() {
        if (ranked.isEmpty()) return null;
        ThreatMatrix.Foe f = ranked.get(0).foe();
        var e = Minecraft.getInstance().level.getEntity(f.id());
        return e == null ? null : e.blockPosition();
    }

    @Override
    protected void onEnable() {
        timer = 0;
    }

    @Override
    protected void onDisable() {
        ranked = List.of();
        escape = null;
        length = 0;
        sandwiched = false;
    }

    /** Qo'lidagi narsaga qarab bir zarba kuchi. Maxluqlarning o'z kuchi mijozga yuborilmaydi, shuning uchun taxmin. */
    private static double attack(LivingEntity e) {
        ItemStack s = e.getMainHandItem();
        if (s.is(Items.BOW) || s.is(Items.CROSSBOW) || s.is(Items.TRIDENT)) return 7;
        if (e instanceof Creeper) return 12;
        double[] sum = {0};
        var modifiers = s.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (modifiers != null) {
            modifiers.forEach(EquipmentSlot.MAINHAND, (attribute, m) -> {
                if (attribute.equals(Attributes.ATTACK_DAMAGE)) sum[0] += m.amount();
            });
        }
        return (e instanceof Player ? 1 : 3) + sum[0];
    }

    @Override
    protected void onTick() {
        if (--timer > 0) return;
        timer = 4;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        ranked = List.of();
        escape = null;
        length = 0;
        sandwiched = false;
        if (p == null || level == null) return;
        List<ThreatMatrix.Foe> foes = new ArrayList<>();
        names.clear();
        for (LivingEntity e : Foes.near(p, level, range.get(), players.get(), hostile.get())) {
            foes.add(new ThreatMatrix.Foe(e.getId(), e.getX(), e.getZ(), e.getX() - e.xo, e.getZ() - e.zo,
                e.getHealth() + e.getAbsorptionAmount(), e.getArmorValue(), attack(e)));
            names.put(e.getId(), e.getName().getString());
        }
        if (foes.isEmpty()) return;
        ranked = ThreatMatrix.rank(foes, p.getX(), p.getZ());
        sandwiched = ThreatMatrix.sandwiched(ranked, p.getX(), p.getZ());
        if (ranked.get(0).distance() > ThreatMatrix.SANDWICH_RANGE && !sandwiched) return;
        escape = ThreatMatrix.escape(ranked, p.getX(), p.getZ(), (x, z) -> walkable(level, p, x, z));
        if (escape == null) return;
        for (int i = 0; i < 10; i++) {
            double part = (i + 1) / 10.0;
            path[i * 3] = p.getX() + (escape.x() - p.getX()) * part;
            path[i * 3 + 1] = p.getY() + 0.1;
            path[i * 3 + 2] = p.getZ() + (escape.z() - p.getZ()) * part;
        }
        length = 10;
    }

    /** Yo'l bo'yi oyoq va bosh bo'sh, ostida 3 blokdan chuqur bo'lmagan qattiq (lava emas) yer bor. */
    private static boolean walkable(ClientLevel level, LocalPlayer p, double x, double z) {
        for (int i = 1; i <= 5; i++) {
            double px = p.getX() + (x - p.getX()) * i / 5.0, pz = p.getZ() + (z - p.getZ()) * i / 5.0;
            BlockPos feet = BlockPos.containing(px, p.getY() + 0.01, pz);
            for (BlockPos at : new BlockPos[] {feet, feet.above()}) {
                if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty() || !level.getFluidState(at).isEmpty()) return false;
            }
            boolean ground = false;
            for (int d = 1; d <= 3 && !ground; d++) {
                BlockPos under = feet.below(d);
                if (level.getFluidState(under).is(FluidTags.LAVA)) return false;
                ground = !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
            }
            if (!ground) return false;
        }
        return true;
    }

    public List<HudCard.Row> rows(double px, double py, double pz, double yaw) {
        if (ranked.isEmpty()) return List.of(new HudCard.Row("Raqib", "yo'q", 0xFF8CF0A0));
        List<HudCard.Row> out = new ArrayList<>();
        for (int i = 0; i < Math.min(3, ranked.size()); i++) {
            ThreatMatrix.Rated r = ranked.get(i);
            out.add(new HudCard.Row((i + 1) + ". " + names.getOrDefault(r.foe().id(), "?"),
                Bearing.describe(r.foe().x() - px, 0, r.foe().z() - pz, yaw), i == 0 ? 0xFFFF6B6B : 0));
        }
        if (sandwiched) out.add(new HudCard.Row("Diqqat", "ikki tomondan!", 0xFFFF6B6B));
        if (escape != null) out.add(new HudCard.Row("Bo'sh tomon", Bearing.side(Bearing.relative(escape.yaw(), yaw)), 0xFF8CF0A0));
        return out;
    }
}
