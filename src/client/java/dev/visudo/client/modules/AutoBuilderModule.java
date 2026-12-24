package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Bearing;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.TickRate;
import dev.visudo.core.build.BuildPlanner;
import dev.visudo.core.schem.Schematic;
import dev.visudo.menu.HudCard;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Chizmani ({@code visudo/schematics/*.schem, *.litematic}) qo'l yetadigan joyda blokma-blok quradi:
 * {@code /visudo build load <nom> [x y z]}. Oddiy bloklar, yog'och/ustunlar (o'qi bilan), yarim bloklar va
 * zinalar qo'llanadi; boshqa turdagi bloklar tashlab ketiladi va soni aytiladi. O'zi yurmaydi: karta keyingi
 * blok qayerdaligini ko'rsatadi.
 */
public final class AutoBuilderModule extends Module {
    private static final Direction[] DIRS = {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    private static final int LOOK_AHEAD = 96;

    /** Qo'yilishi kerak bo'lgan bitta ish. {@code state} null bo'lsa bu vaqtinchalik tayanch. */
    private static final class Job {
        final BlockPos pos;
        final BlockState state;
        final int supports;

        Job(BlockPos pos, BlockState state, int supports) {
            this.pos = pos;
            this.state = state;
            this.supports = supports;
        }
    }

    private final IntSetting delay = add(new IntSetting("delay", "Blok qo'yishlar orasidagi tik.", 2, 1, 20));
    private final BoolSetting card = add(new BoolSetting("card", "Holat kartasini ko'rsatadi.", true));

    private final List<Job> jobs = new ArrayList<>();
    private final List<BlockPos> removals = new ArrayList<>();
    private final Place.Hand hand = new Place.Hand();
    private ClientLevel level;
    private Job turning;
    private BlockPos digging, next;
    private String missing = "";
    private int total, done, skipped, timer;
    /** Yetmaydigan blokka borish: avtopilot bilan. */
    private static final int[][] STAND = {{-2, 0}, {2, 0}, {0, -2}, {0, 2}, {-2, -2}, {2, 2}, {-2, 2}, {2, -2}};
    private static final int WALK_TRIES = 8, WALK_WAIT = 20;
    private boolean walking;
    private Job walkJob;
    private int walkAttempts, walkWait;
    private boolean finished;

    public AutoBuilderModule() {
        super("auto-builder", "Chizma (.schem, .litematic) bo'yicha qo'l yetadigan joyda quradi (/visudo build load).", Category.WORLD);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public boolean showCard() {
        return card.get();
    }

    public int total() {
        return total;
    }

    public int done() {
        return done;
    }

    public int skipped() {
        return skipped;
    }

    public boolean finished() {
        return finished;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (digging != null && mc.gameMode != null) mc.gameMode.stopDestroyBlock();
        hand.restore(mc.player);
        jobs.clear();
        removals.clear();
        turning = null;
        digging = next = null;
        if (walking) {
            AutopilotModule.stop();
            walking = false;
        }
    }

    private static BlockState parse(String text) {
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser
                .parseForBlock(BuiltInRegistries.BLOCK, text, false).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return null;
        }
    }

    /** Qaysi tomonga bosib qo'yilsa blok kerakli holatda bo'ladi; 0 = bu blok turi qo'llanmaydi. */
    private static int supportsFor(BlockState s) {
        Block b = s.getBlock();
        if (s.hasProperty(BlockStateProperties.WATERLOGGED) && s.getValue(BlockStateProperties.WATERLOGGED)) return 0;
        if (b instanceof SlabBlock) {
            SlabType type = s.getValue(SlabBlock.TYPE);
            if (type == SlabType.DOUBLE) return 0;
            return BuildPlanner.HORIZONTAL | (type == SlabType.TOP ? BuildPlanner.UP : BuildPlanner.DOWN);
        }
        if (b instanceof StairBlock) return BuildPlanner.HORIZONTAL | (s.getValue(StairBlock.HALF) == Half.TOP ? BuildPlanner.UP : BuildPlanner.DOWN);
        if (b instanceof net.minecraft.world.level.block.EntityBlock) return 0;
        if (!(b.asItem() instanceof BlockItem item) || item.getBlock() != b) return 0;
        if (!s.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) return 0;
        if (b instanceof RotatedPillarBlock) {
            return switch (s.getValue(RotatedPillarBlock.AXIS)) {
                case X -> BuildPlanner.WEST | BuildPlanner.EAST;
                case Y -> BuildPlanner.DOWN | BuildPlanner.UP;
                case Z -> BuildPlanner.NORTH | BuildPlanner.SOUTH;
            };
        }
        // Qolgan yo'nalishli bloklar (piston, kuzatuvchi...) qarash burchagiga bog'liq: hozircha qo'llanmaydi.
        if (s.hasProperty(BlockStateProperties.FACING) || s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return 0;
        return b instanceof FallingBlock ? BuildPlanner.DOWN : BuildPlanner.ANY;
    }

    private static boolean matches(BlockState have, BlockState want) {
        if (have.getBlock() != want.getBlock()) return false;
        if (want.getBlock() instanceof SlabBlock) return have.getValue(SlabBlock.TYPE) == want.getValue(SlabBlock.TYPE);
        if (want.getBlock() instanceof StairBlock) {
            return have.getValue(StairBlock.HALF) == want.getValue(StairBlock.HALF) && have.getValue(StairBlock.FACING) == want.getValue(StairBlock.FACING);
        }
        return !(want.getBlock() instanceof RotatedPillarBlock) || have.getValue(RotatedPillarBlock.AXIS) == want.getValue(RotatedPillarBlock.AXIS);
    }

    /** Rejani tuzadi va modulni yoqadi. Qaytadi: false bo'lsa hech narsa qurilmaydi. */
    public boolean start(Schematic schematic, BlockPos origin) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        if (isEnabled()) Modules.setEnabled(this, false);
        level = mc.level;
        Map<BlockPos, BlockState> states = new HashMap<>();
        List<BuildPlanner.Target> targets = new ArrayList<>();
        skipped = done = timer = 0;
        finished = false;
        missing = "";
        for (Schematic.Cell c : schematic.cells()) {
            BlockPos pos = origin.offset(c.x(), c.y(), c.z());
            BlockState want = parse(c.state());
            int supports = want == null ? 0 : supportsFor(want);
            if (supports == 0) {
                skipped++;
                continue;
            }
            if (matches(level.getBlockState(pos), want)) continue;
            states.put(pos, want);
            targets.add(new BuildPlanner.Target(new BuildPlanner.Pos(pos.getX(), pos.getY(), pos.getZ()), supports));
        }
        BuildPlanner.Plan plan = BuildPlanner.plan(targets, (x, y, z) -> {
            BlockState s = level.getBlockState(new BlockPos(x, y, z));
            return !s.isAir() && !s.canBeReplaced() && s.getFluidState().isEmpty();
        });
        skipped += plan.unreachable().size();
        jobs.clear();
        removals.clear();
        for (BuildPlanner.Step step : plan.places()) {
            BlockPos pos = new BlockPos(step.pos().x(), step.pos().y(), step.pos().z());
            BlockState want = step.scaffold() ? null : states.get(pos);
            jobs.add(new Job(pos, want, want == null ? BuildPlanner.ANY : supportsFor(want)));
        }
        for (BuildPlanner.Pos p : plan.removals()) removals.add(new BlockPos(p.x(), p.y(), p.z()));
        total = jobs.size() + removals.size();
        if (total == 0) {
            Chat.info("qo'yiladigan blok yo'q (o'tkazib yuborilgan: " + skipped + ")");
            return false;
        }
        return Modules.setEnabled(this, true);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) return;
        if (mc.level != level) {
            Modules.setEnabled(this, false);
            return;
        }
        if (mc.screen != null || p.isUsingItem() || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown()) return;
        if (turning != null) { // burilish serverga yuborildi: endi bosish mumkin
            Job job = turning;
            turning = null;
            click(mc, job);
            return;
        }
        if (--timer > 0) return;
        missing = "";
        if (!jobs.isEmpty()) place(mc, p);
        else if (!removals.isEmpty()) remove(mc, p);
        else {
            finished = true;
            Chat.info("qurilish tugadi: " + done + " ta blok, o'tkazib yuborilgan " + skipped);
            Modules.setEnabled(this, false);
        }
    }

    private void place(Minecraft mc, LocalPlayer p) {
        next = jobs.get(0).pos;
        for (int i = 0; i < Math.min(LOOK_AHEAD, jobs.size()); i++) {
            Job job = jobs.get(i);
            BlockState have = level.getBlockState(job.pos);
            if (job.state != null ? matches(have, job.state) : !have.isAir() && !have.canBeReplaced()) {
                jobs.remove(i--);
                done++;
                continue;
            }
            if (!Place.canReplace(level, job.pos) || p.getBoundingBox().intersects(new AABB(job.pos)) || clickOn(p, job) == null) continue;
            int slot = slotFor(mc, p, job);
            if (slot == -2) return; // inventardan hotbar'ga olib kelindi, keyingi tikda qo'yiladi
            if (slot < 0) continue;
            hand.select(p, slot);
            next = job.pos;
            if (job.state != null && job.state.getBlock() instanceof StairBlock) {
                p.setYRot(job.state.getValue(StairBlock.FACING).toYRot()); // zina qaragan tomoningizga qarab qo'yiladi
                turning = job;
            } else {
                click(mc, job);
            }
            return;
        }
        walkToward(mc, p);
    }

    /**
     * Hech bir blok qo'l yetadigan masofada emas: eng yaqin qolgan blokka avtopilot bilan boradi va u yerdan qo'yadi.
     * {@value #WALK_TRIES} marta yo'l topilmasa, bu blokni o'tkazib yuboradi.
     */
    private void walkToward(Minecraft mc, LocalPlayer p) {
        if (jobs.isEmpty() || AutopilotModule.active()) return;
        if (walkWait > 0) {
            walkWait--;
            return;
        }
        Job target = null;
        double best = Double.MAX_VALUE;
        for (Job j : jobs) {
            double d = p.distanceToSqr(j.pos.getX() + 0.5, j.pos.getY(), j.pos.getZ() + 0.5);
            if (d < best) {
                best = d;
                target = j;
            }
        }
        if (target != walkJob) {
            walkJob = target;
            walkAttempts = 0;
        }
        if (walkAttempts >= WALK_TRIES) {
            jobs.remove(target);
            skipped++;
            walkAttempts = 0;
            walkJob = null;
            Chat.info("yo'l topilmadi, blok o'tkazib yuborildi: " + target.pos);
            return;
        }
        walkAttempts++;
        walkWait = WALK_WAIT;
        BlockPos stand = standingNear(target.pos, walkAttempts - 1);
        if (stand == null) return;
        if (AutopilotModule.goTo(stand.getX(), stand.getY(), stand.getZ())) walking = true;
    }

    /** Blok yonida turish mumkin bo'lgan joy (pastida qattiq yer, o'zida va ustida bo'sh); yo'q bo'lsa null. */
    private BlockPos standingNear(BlockPos at, int k) {
        int[] o = STAND[Math.floorMod(k, STAND.length)];
        BlockPos c = at.offset(o[0], 0, o[1]);
        boolean ground = !level.getBlockState(c.below()).getCollisionShape(level, c.below()).isEmpty();
        boolean free = Place.canReplace(level, c) && Place.canReplace(level, c.above());
        return ground && free ? c : null;
    }

    /** Bosiladigan qo'shni blok yuzi; hozir imkon bo'lmasa null. */
    private BlockHitResult clickOn(LocalPlayer p, Job job) {
        double reach = Breaking.reach(p);
        boolean top = job.state != null && (job.state.getBlock() instanceof SlabBlock && job.state.getValue(SlabBlock.TYPE) == SlabType.TOP
            || job.state.getBlock() instanceof StairBlock && job.state.getValue(StairBlock.HALF) == Half.TOP);
        for (int d = 0; d < 6; d++) {
            if ((job.supports & 1 << d) == 0) continue;
            BlockPos support = job.pos.relative(DIRS[d]);
            BlockState s = level.getBlockState(support);
            if (s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty() || Breaking.distSq(p, support) > reach * reach) continue;
            Direction face = DIRS[d].getOpposite();
            Vec3 at = Vec3.atCenterOf(support).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
            // Yon yuzga bosilganda balandlik yarim blok/zinaning ustki yoki pastki bo'lishini belgilaydi.
            if (face.getAxis().isHorizontal()) at = at.add(0, top ? 0.25 : -0.25, 0);
            return new BlockHitResult(at, face, support, false);
        }
        return null;
    }

    private void click(Minecraft mc, Job job) {
        LocalPlayer p = mc.player;
        BlockHitResult hit = clickOn(p, job);
        if (hit == null || !Place.canReplace(level, job.pos)) return;
        if (mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, hit) instanceof InteractionResult.Success) {
            p.swing(InteractionHand.MAIN_HAND);
            timer = TickRate.shared().scale(delay.get());
        } else {
            timer = 10;
        }
    }

    /** Kerakli blok turgan hotbar joyi; -2 = sumkadan olib kelindi; -1 = blok yo'q. */
    private int slotFor(Minecraft mc, LocalPlayer p, Job job) {
        if (job.state == null) {
            int slot = Place.findSlot(p, List.of("dirt", "cobblestone", "netherrack"), true);
            if (slot < 0) missing = "tayanch bloki";
            return slot;
        }
        Block want = job.state.getBlock();
        for (int i = 0; i < 9; i++) if (is(p.getInventory().getItem(i), want)) return i;
        if (Inv.ready(mc)) {
            for (int i = Inv.BAG_FIRST; i < Inv.BAG_END; i++) {
                if (is(Inv.stack(p, i), want)) {
                    Inv.exchange(mc, i, Inv.HOTBAR_END - 1);
                    return -2;
                }
            }
        }
        missing = BuiltInRegistries.BLOCK.getKey(want).getPath();
        return -1;
    }

    private static boolean is(ItemStack s, Block b) {
        return s.getItem() instanceof BlockItem item && item.getBlock() == b;
    }

    private void remove(Minecraft mc, LocalPlayer p) {
        double reach = Breaking.reach(p);
        BlockPos pos = removals.get(0);
        next = pos;
        if (!Breaking.breakable(level, pos)) {
            removals.remove(0);
            done++;
            digging = null;
            return;
        }
        if (Breaking.distSq(p, pos) > reach * reach) return;
        hand.restore(p);
        digging = pos;
        Breaking.dig(mc, pos);
    }

    public List<HudCard.Row> rows(double px, double py, double pz, double yaw) {
        List<HudCard.Row> rows = new ArrayList<>();
        rows.add(new HudCard.Row("Bajarildi", done + " / " + total, 0xFF8CF0A0));
        if (skipped > 0) rows.add(new HudCard.Row("Qo'llanmaydi", String.valueOf(skipped), 0xFFFFD84A));
        if (!missing.isEmpty()) rows.add(new HudCard.Row("Yetishmaydi", missing, 0xFFFF6B6B));
        if (next != null) rows.add(new HudCard.Row("Keyingi", Bearing.describe(next.getX() + 0.5 - px, next.getY() + 0.5 - py, next.getZ() + 0.5 - pz, yaw), 0));
        return rows;
    }
}
