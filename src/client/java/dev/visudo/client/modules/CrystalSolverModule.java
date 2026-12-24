package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Blast;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.combat.BlastGrid;
import dev.visudo.core.combat.ChainPlanner;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Nishon atrofidagi 6×6×6 katakdan 1..3 ta kristalli zanjir rejasini tuzadi: qaysi obsidianga, qaysi tartibda.
 * Rejani ekranda belgilaydi; {@code execute} yoqilsa o'zi bajaradi va har qadam oldidan o'z zararingizni haqiqiy
 * dunyoda qayta hisoblaydi. O'yinning o'z masofasidan uzoqqa bosmaydi.
 */
public final class CrystalSolverModule extends Module {
    private static final int HALF = 8, SIZE = 2 * HALF + 1;

    private enum Stage { IDLE, PLACE, HIT, WAIT }

    private final BoolSetting players = add(new BoolSetting("players", "Boshqa o'yinchilarni nishon qiladi.", true));
    private final BoolSetting hostile = add(new BoolSetting("hostile", "Dushman maxluqlarni nishon qiladi.", true));
    private final IntSetting steps = add(new IntSetting("steps", "Zanjirda ko'pi bilan nechta kristal.", 3, 1, 3));
    private final DoubleSetting maxSelf = add(new DoubleSetting("max-self", "Bitta portlash o'zingizga shundan ko'p zarar bermaydi.", 6.0, 0.0, 20.0));
    private final BoolSetting execute = add(new BoolSetting("execute", "Rejani o'zi bajaradi (o'chiq bo'lsa faqat ko'rsatadi).", false));
    private final DoubleSetting worth = add(new DoubleSetting("min-total", "execute uchun rejaning eng kam jami zarari (o'ldirsa shart emas).", 8.0, 1.0, 40.0));
    private final BoolSetting mark = add(new BoolSetting("mark", "Reja bloklarini ekranda belgilaydi.", true));
    private final BoolSetting card = add(new BoolSetting("card", "Kartani ko'rsatadi.", true));

    private final Place.Hand hand = new Place.Hand();
    private ChainPlanner.Plan plan = ChainPlanner.Plan.NONE, running;
    private Stage stage = Stage.IDLE;
    private int step, timer, rest, completed;
    private String targetName = "";

    public CrystalSolverModule() {
        super("crystal-solver", "2-3 kristalli zanjir portlash rejasini hisoblaydi (crystal PvP).", Category.COMBAT);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public ChainPlanner.Plan plan() {
        return running != null ? running : plan;
    }

    /** Oxirigacha bajarilgan zanjirlar soni. */
    public int completed() {
        return completed;
    }

    public boolean showMark() {
        return mark.get();
    }

    public boolean showCard() {
        return card.get();
    }

    @Override
    protected void onEnable() {
        stage = Stage.IDLE;
        plan = ChainPlanner.Plan.NONE;
        running = null;
        timer = rest = completed = 0;
        targetName = "";
    }

    @Override
    protected void onDisable() {
        hand.restore(Minecraft.getInstance().player);
        plan = ChainPlanner.Plan.NONE;
        running = null;
        stage = Stage.IDLE;
    }

    private static BlastGrid grid(ClientLevel level, BlockPos centre) {
        BlastGrid g = new BlastGrid(centre.getX() - HALF, centre.getY() - HALF, centre.getZ() - HALF, SIZE);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = -HALF; x <= HALF; x++) {
            for (int y = -HALF; y <= HALF; y++) {
                for (int z = -HALF; z <= HALF; z++) {
                    BlockState s = level.getBlockState(pos.set(centre.getX() + x, centre.getY() + y, centre.getZ() + z));
                    if (s.isAir()) continue;
                    float r = Math.max(s.getBlock().getExplosionResistance(), s.getFluidState().getExplosionResistance());
                    g.set(pos.getX(), pos.getY(), pos.getZ(), r, s.isCollisionShapeFullBlock(level, pos));
                }
            }
        }
        return g;
    }

    private static ChainPlanner.Body body(ClientLevel level, LivingEntity e) {
        return new ChainPlanner.Body(e.getX(), e.getY(), e.getZ(), e.getBbWidth(), e.getBbHeight(), e.getArmorValue(),
            e.getAttributeValue(Attributes.ARMOR_TOUGHNESS), CrystalAuraModule.epf(level, e), e instanceof Player,
            e.getHealth() + e.getAbsorptionAmount());
    }

    /** Kristal turadigan 1×2×1 joyda hech kim va hech narsa yo'qligi (o'yin qoidasi). */
    private static boolean free(ClientLevel level, LocalPlayer p, BlockPos base) {
        BlockPos up = base.above();
        AABB box = new AABB(up.getX(), up.getY(), up.getZ(), up.getX() + 1, up.getY() + 2, up.getZ() + 1);
        return !p.getBoundingBox().intersects(box) && level.getEntities(p, box).isEmpty();
    }

    private static boolean crystalBase(ClientLevel level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return s.is(Blocks.OBSIDIAN) || s.is(Blocks.BEDROCK);
    }

    private static Vec3 top(BlockPos base) {
        return new Vec3(base.getX() + 0.5, base.getY() + 1.0, base.getZ() + 0.5);
    }

    /** O'yinning o'z blok masofasi (kristal blokning ustki yuziga bosiladi). */
    private static double reach(LocalPlayer p) {
        return p.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
    }

    private void solve(LocalPlayer p, ClientLevel level) {
        plan = ChainPlanner.Plan.NONE;
        targetName = "";
        List<LivingEntity> foes = Foes.near(p, level, 9, players.get(), hostile.get());
        if (foes.isEmpty()) return;
        LivingEntity target = foes.get(0);
        targetName = target.getName().getString();
        BlockPos centre = target.blockPosition();
        double reach = reach(p);
        List<ChainPlanner.Base> bases = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(centre.offset(-3, -3, -3), centre.offset(2, 2, 2))) {
            if (!crystalBase(level, at) || top(at).distanceTo(p.getEyePosition()) > reach || !free(level, p, at)) continue;
            bases.add(new ChainPlanner.Base(at.getX(), at.getY(), at.getZ()));
        }
        if (bases.isEmpty()) return;
        plan = ChainPlanner.plan(grid(level, centre), body(level, target), body(level, p), bases, steps.get(), maxSelf.get(),
            level.getDifficulty().getId());
    }

    /** Portlash hozir, haqiqiy dunyoda, o'zingiz uchun xavfsizmi. */
    private boolean safe(LocalPlayer p, ClientLevel level, Vec3 at) {
        double exposure = grid(level, p.blockPosition()).exposure(at.x, at.y, at.z, p.getX(), p.getY(), p.getZ(), p.getBbWidth(), p.getBbHeight());
        double own = Blast.toTarget(Math.sqrt(p.distanceToSqr(at)), exposure, p.getArmorValue(),
            p.getAttributeValue(Attributes.ARMOR_TOUGHNESS), CrystalAuraModule.epf(level, p), level.getDifficulty().getId(), true);
        return own <= maxSelf.get() && own < p.getHealth() + p.getAbsorptionAmount() - 1;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null || !p.isAlive()) return;
        if (stage != Stage.IDLE) {
            run(mc, p, level);
            return;
        }
        if (rest > 0) rest--;
        if (--timer > 0) return;
        timer = 5;
        solve(p, level);
        Module aura = Modules.get("crystal-aura");
        if (execute.get() && rest == 0 && mc.screen == null && !p.isSpectator() && (aura == null || !aura.isEnabled())
            && !plan.steps().isEmpty() && (plan.kills() || plan.target() >= worth.get()) && crystalSlot(p) != -2) {
            running = plan;
            step = 0;
            stage = Stage.PLACE;
            timer = 40;
        }
    }

    /** Hotbar uyasi; -1 qo'shimcha qo'lda; -2 kristal yo'q. */
    private static int crystalSlot(LocalPlayer p) {
        if (p.getOffhandItem().is(Items.END_CRYSTAL)) return -1;
        for (int i = 0; i < 9; i++) if (p.getInventory().getItem(i).is(Items.END_CRYSTAL)) return i;
        return -2;
    }

    private void run(Minecraft mc, LocalPlayer p, ClientLevel level) {
        if (mc.screen != null) {
            stop(p, "oyna ochildi");
            return;
        }
        ChainPlanner.Base b = running.steps().get(step).base();
        BlockPos base = new BlockPos(b.x(), b.y(), b.z());
        switch (stage) {
            case PLACE -> {
                // Qulagan blok bo'laklari joyni bir muddat band qilib turishi mumkin: kutamiz.
                if (--timer <= 0) {
                    stop(p, "joy bo'shamadi");
                    return;
                }
                if (!crystalBase(level, base) || !level.isEmptyBlock(base.above()) || !free(level, p, base)) return;
                int slot = crystalSlot(p);
                if (slot == -2 || top(base).distanceTo(p.getEyePosition()) > reach(p) || !safe(p, level, top(base))) {
                    stop(p, slot == -2 ? "kristal tugadi" : "xavfsiz emas");
                    return;
                }
                if (slot >= 0) hand.select(p, slot);
                InteractionHand use = slot < 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                InteractionResult r = mc.gameMode.useItemOn(p, use, new BlockHitResult(top(base), Direction.UP, base, false));
                if (r instanceof InteractionResult.Success) {
                    p.swing(use);
                    stage = Stage.HIT;
                    timer = 20;
                }
            }
            case HIT -> {
                for (EndCrystal c : level.getEntitiesOfClass(EndCrystal.class, new AABB(base.above()))) {
                    if (!safe(p, level, c.position())) {
                        stop(p, "xavfsiz emas");
                        return;
                    }
                    mc.gameMode.attack(p, c);
                    p.swing(InteractionHand.MAIN_HAND);
                    stage = Stage.WAIT;
                    timer = ChainPlanner.STEP_TICKS + 2;
                    return;
                }
                if (--timer <= 0) stop(p, "kristal paydo bo'lmadi");
            }
            case WAIT -> {
                if (--timer > 0) return;
                if (++step < running.steps().size()) {
                    stage = Stage.PLACE;
                    timer = 40;
                } else {
                    completed++;
                    stop(p, null);
                }
            }
            default -> stop(p, null);
        }
    }

    private void stop(LocalPlayer p, String why) {
        if (why != null) Chat.info("zanjir to'xtadi: " + why);
        hand.restore(p);
        stage = Stage.IDLE;
        running = null;
        rest = 60;
        timer = 5;
    }

    public List<HudCard.Row> rows() {
        ChainPlanner.Plan now = plan();
        if (targetName.isEmpty()) return List.of(new HudCard.Row("Nishon", "yo'q", 0));
        if (now.steps().isEmpty()) return List.of(new HudCard.Row("Nishon", targetName, 0), new HudCard.Row("Reja", "xavfsiz joy yo'q", 0xFFFFD84A));
        return List.of(new HudCard.Row("Nishon", targetName, 0),
            new HudCard.Row("Kristallar", String.valueOf(now.steps().size()), 0),
            new HudCard.Row("Nishonga zarar", Math.round(now.target()) + (now.kills() ? " (o'ldiradi)" : ""), 0xFF8CF0A0),
            new HudCard.Row("O'zingizga", "ko'pi bilan " + (long) Math.ceil(now.self()), now.self() > 0 ? 0xFFFF6B6B : 0),
            new HudCard.Row("Holat", stage == Stage.IDLE ? "tayyor" : "bajarilyapti " + (step + 1) + "/" + running.steps().size(), 0));
    }
}
