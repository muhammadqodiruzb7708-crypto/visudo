package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.combat.TrapPlan;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.AABB;

/**
 * Yaqindagi raqib qayoqqa ketayotganini hisoblab, yo'liga to'r, devor va tushadigan blok qo'yadi. Bloklar hotbarda
 * bo'lishi kerak; o'yinning o'z masofasidan uzoqqa qo'ymaydi.
 */
public final class AutoTrapModule extends Module {
    private static final List<String> WALL = List.of("obsidian", "crying_obsidian", "cobblestone", "stone", "cobbled_deepslate");
    private static final List<String> HEAVY = List.of("anvil", "chipped_anvil", "damaged_anvil", "sand", "red_sand", "gravel");

    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarni nishon qiladi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni nishon qiladi.", false));
    private final DoubleSetting range = add(new DoubleSetting("range", "Nishon shu masofada bo'lsa ishlaydi.", 5.0, 2.0, 7.0));
    private final BoolSetting web = add(new BoolSetting("web", "O'rgimchak to'ri qo'yadi.", true));
    private final BoolSetting wall = add(new BoolSetting("wall", "Qochish yo'liga devor qo'yadi.", true));
    private final BoolSetting drop = add(new BoolSetting("drop", "Oyog'ida to'r bo'lmasa, boshi ustidan qum, shag'al yoki sandon tashlaydi.", true));
    private final IntSetting delay = add(new IntSetting("delay", "Qo'yishlar orasidagi tik.", 3, 1, 20));

    private final Place.Hand hand = new Place.Hand();
    private int targetId = -1, cooldown, placed;
    private double lastX, lastZ, vx, vz;
    private boolean warned;

    public AutoTrapModule() {
        super("auto-trap", "Raqibning qochish yo'liga to'r, devor va tushadigan blok qo'yadi.", Category.COMBAT);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public int placed() {
        return placed;
    }

    @Override
    protected void onEnable() {
        targetId = -1;
        cooldown = placed = 0;
        warned = false;
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null || mc.screen != null || !p.isAlive() || p.isSpectator() || p.isUsingItem()) return;
        List<LivingEntity> foes = Foes.near(p, level, range.get(), players.get(), hostile.get());
        if (foes.isEmpty()) {
            targetId = -1;
            hand.restore(p);
            return;
        }
        LivingEntity t = foes.get(0);
        if (t.getId() != targetId) {
            targetId = t.getId();
            vx = vz = 0;
        } else {
            // Silliqlangan tezlik: tarmoq silkinishi bitta tikda yo'nalishni o'zgartirib yubormaydi.
            vx = vx * 0.6 + (t.getX() - lastX) * 0.4;
            vz = vz * 0.6 + (t.getZ() - lastZ) * 0.4;
        }
        lastX = t.getX();
        lastZ = t.getZ();
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        boolean wanted = false;
        for (TrapPlan.Action a : TrapPlan.plan(t.getX(), t.getY(), t.getZ(), vx, vz, web.get(), wall.get(), drop.get())) {
            BlockPos pos = new BlockPos(a.x(), a.y(), a.z());
            if (!Place.canReplace(level, pos) || !level.getFluidState(pos).isEmpty()) continue;
            // Devor mavjudot turgan katakka qo'yilmaydi; tushadigan blok faqat osti bo'sh bo'lsa ma'noli.
            if (a.kind() == TrapPlan.Kind.WALL && !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) continue;
            if (a.kind() == TrapPlan.Kind.DROP && !droppable(level, pos)) continue;
            int slot = switch (a.kind()) {
                case WEB -> find(p, List.of("cobweb"));
                case WALL -> Place.findSlot(p, WALL, false);
                case DROP -> find(p, HEAVY);
            };
            if (slot < 0) continue;
            wanted = true;
            if (!Place.possible(mc, pos)) continue;
            hand.select(p, slot);
            if (Place.place(mc, pos)) {
                placed++;
                cooldown = delay.get();
                return;
            }
        }
        if (!wanted) {
            hand.restore(p);
            if (!warned && placed == 0 && find(p, List.of("cobweb")) < 0 && find(p, HEAVY) < 0 && Place.findSlot(p, WALL, false) < 0) {
                warned = true;
                Chat.info("Hotbarda tuzoq uchun blok yo'q (to'r, obsidian yoki qum kerak).");
            }
        }
    }

    /**
     * To'r ichiga tushgan blok qo'yilmay buyumga aylanadi (va to'r sandonning zarbasini ham yo'qotadi), shuning
     * uchun oyog'ida to'r bor nishonga tashlanmaydi. Oldingi tashlangan blok hali havoda bo'lsa ham kutiladi.
     */
    private static boolean droppable(ClientLevel level, BlockPos pos) {
        BlockPos feet = pos.below(2);
        if (!FallingBlock.isFree(level.getBlockState(pos.below())) || level.getBlockState(feet).is(Blocks.COBWEB)) return false;
        AABB column = new AABB(feet.getX(), feet.getY(), feet.getZ(), feet.getX() + 1, pos.getY() + 1, feet.getZ() + 1);
        return level.getEntitiesOfClass(FallingBlockEntity.class, column).isEmpty();
    }

    private static int find(LocalPlayer p, List<String> ids) {
        for (String id : ids) {
            for (int i = 0; i < 9; i++) {
                var s = p.getInventory().getItem(i);
                if (!s.isEmpty() && Inv.path(s).equals(id)) return i;
            }
        }
        return -1;
    }
}
