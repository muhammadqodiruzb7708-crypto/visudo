package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.HighwayPlan;
import dev.visudo.core.HighwayPlan.Task;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Builds a straight road (a highway) in the direction you face: a floor, rails on both sides and a free space above.
 * It digs what is in the way with a pickaxe from the hotbar, puts blocks from the hotbar the way a right click does,
 * and walks forward when the stretch in front of it is finished. Everything is done with ordinary digging and clicking
 * within reach. Needs a pickaxe and building blocks in the hotbar. For your own world or server.
 */
public final class HighwayBuilderModule extends Module {
    private static final List<String> PREFERRED = List.of("obsidian", "netherrack", "cobblestone", "stone", "cobbled_deepslate", "dirt");
    private static final String[] PICKAXES = {"netherite_pickaxe", "diamond_pickaxe", "iron_pickaxe", "stone_pickaxe", "golden_pickaxe", "wooden_pickaxe"};

    private final ChoiceSetting direction = add(new ChoiceSetting("direction", "Yo'l yo'nalishi (auto = qaragan tomon).", "auto", "auto", "north", "south", "east", "west"));
    private final IntSetting width = add(new IntSetting("width", "Yo'l kengligi (relslar bilan birga).", 4, 1, 15));
    private final IntSetting height = add(new IntSetting("height", "Yo'l usti bo'sh joy balandligi.", 4, 2, 8));
    private final BoolSetting rails = add(new BoolSetting("rails", "Ikki chetga bir blok baland to'siq qo'yadi.", true));
    private final IntSetting length = add(new IntSetting("length", "Necha blok yo'l qurish (0 = to'xtamaydi).", 0, 0, 5000));
    private final IntSetting ahead = add(new IntSetting("ahead", "Oldinda necha qatorni oldindan tayyorlaydi.", 2, 1, 4));
    private final IntSetting delay = add(new IntSetting("delay", "Blok qo'yishlar orasidagi tik.", 0, 0, 5));
    private final BoolSetting mine = add(new BoolSetting("mine", "Yo'ldagi bloklarni qazib tozalaydi.", true));
    private final BoolSetting walk = add(new BoolSetting("walk", "Qator tayyor bo'lsa o'zi oldinga yuradi.", true));
    private final BoolSetting any = add(new BoolSetting("any-block", "Maxsus blok bo'lmasa hotbardagi har qanday oddiy blokni ishlatadi.", true));
    private final Place.Hand hand = new Place.Hand();
    private HighwayPlan plan;
    private BlockPos current;
    private boolean walking, finished, warned;
    private int cooldown, stuck, placed, dug;

    public HighwayBuilderModule() {
        super("highway-builder", "Qaragan tomonga to'g'ri yo'l quradi: pol, to'siq va bo'sh joy (qazib, qo'yib, yurib).", Category.WORLD);
        group("Yo'l", direction, width, height, rails, length);
        group("Ishlash", mine, walk, any, ahead, delay);
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public int placed() {
        return placed;
    }

    public int dug() {
        return dug;
    }

    /** True when the last run reached its {@code length} and switched itself off. */
    public boolean finished() {
        return finished;
    }

    @Override
    protected void onEnable() {
        placed = dug = stuck = cooldown = 0;
        current = null;
        walking = finished = warned = false;
        plan = null;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null) return;
        Direction dir = switch (direction.get()) {
            case "north" -> Direction.NORTH;
            case "south" -> Direction.SOUTH;
            case "east" -> Direction.EAST;
            case "west" -> Direction.WEST;
            default -> Direction.fromYRot(p.getYRot());
        };
        BlockPos o = p.blockPosition();
        plan = new HighwayPlan(o.getX(), o.getY(), o.getZ(), dir.getStepX(), dir.getStepZ(), width.get(), height.get(), rails.get());
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (walking) mc.options.keyUp.setDown(false);
        walking = false;
        if (mc.gameMode != null && current != null) mc.gameMode.stopDestroyBlock();
        current = null;
        hand.restore(mc.player);
        plan = null;
    }

    private static int look(ClientLevel level, int x, int y, int z) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState st = level.getBlockState(pos);
        if (st.isAir()) return HighwayPlan.AIR;
        if (st.getBlock() instanceof LiquidBlock) return HighwayPlan.LIQUID;
        if (st.canBeReplaced()) return HighwayPlan.AIR;
        if (st.getDestroySpeed(level, pos) < 0f) return HighwayPlan.HARD;
        return HighwayPlan.SOLID;
    }

    private static int pickaxe(LocalPlayer p) {
        for (String name : PICKAXES) {
            for (int i = 0; i < 9; i++) if (Inv.path(p.getInventory().getItem(i)).equals(name)) return i;
        }
        return -1;
    }

    private static BlockPos at(Task t) {
        return new BlockPos(t.cell().x(), t.cell().y(), t.cell().z());
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null) return;
        if (plan == null) {
            Modules.setEnabled(this, false);
            return;
        }
        if (mc.screen != null) {
            setWalking(mc, false);
            return;
        }
        if (cooldown > 0) cooldown--;
        int cur = Math.max(0, plan.slice(p.getX(), p.getZ()));
        int len = length.get();
        int last = cur + ahead.get();
        if (len > 0) last = Math.min(last, len - 1);
        List<Task> tasks = plan.tasks(cur, last, (x, y, z) -> look(level, x, y, z));

        if (current != null && level.getBlockState(current).isAir()) {
            dug++;
            current = null;
        }
        if (len > 0 && cur >= len - 1 && tasks.isEmpty()) {
            finished = true;
            Chat.info("Yo'l tayyor: " + placed + " blok qo'yildi, " + dug + " blok qazildi.");
            Modules.setEnabled(this, false);
            return;
        }

        double r = Breaking.reach(p), r2 = r * r;
        Task dig = null, put = null, blocked = null;
        double best = Double.MAX_VALUE;
        for (Task t : tasks) {
            BlockPos pos = at(t);
            switch (t.action()) {
                case BLOCKED -> {
                    if (blocked == null) blocked = t;
                }
                case DIG -> {
                    if (!mine.get()) break;
                    double d = Breaking.distSq(p, pos);
                    if (d > r2) break;
                    if (pos.equals(current)) {
                        dig = t;
                        best = -1;
                    } else if (best >= 0 && d < best) {
                        dig = t;
                        best = d;
                    }
                }
                case PLACE -> {
                    if (put == null && Place.possible(mc, pos)) put = t;
                }
            }
        }

        boolean acted = false;
        if (dig != null) {
            int tool = pickaxe(p);
            if (tool >= 0) hand.select(p, tool);
            current = at(dig);
            acted = Breaking.dig(mc, current);
        } else {
            if (current != null) {
                mc.gameMode.stopDestroyBlock();
                current = null;
            }
            if (put != null && cooldown == 0) {
                int slot = Place.findSlot(p, PREFERRED, any.get());
                if (slot < 0) {
                    if (!warned) {
                        warned = true;
                        Chat.info("Hotbarda qurilish bloki yo'q.");
                    }
                } else {
                    hand.select(p, slot);
                    if (Place.place(mc, at(put))) {
                        placed++;
                        cooldown = delay.get();
                        acted = true;
                    }
                }
            }
        }
        if (acted) {
            stuck = 0;
            setWalking(mc, false);
            return;
        }

        boolean go = false;
        if (walk.get() && p.onGround() && (len == 0 || cur + 1 <= len - 1)) {
            boolean near = false;
            for (Task t : tasks) if (t.slice() <= cur + 1) near = true;
            if (!near) {
                int[] c = plan.column(cur + 1, 0);
                go = !Place.canReplace(level, new BlockPos(c[0], plan.oy - 1, c[1])); // never walk onto a missing floor
            }
        }
        if (go) {
            double tx = plan.ox + 0.5 + plan.dx * (cur + 1), tz = plan.oz + 0.5 + plan.dz * (cur + 1);
            p.setYRot((float) Math.toDegrees(Math.atan2(-(tx - p.getX()), tz - p.getZ())));
            stuck = 0;
        } else if (!tasks.isEmpty() && ++stuck == 100) {
            Chat.info(blocked != null ? "Qazib bo'lmaydigan blok yo'lni to'sdi." : "Davom eta olmayapman: blokka yetib bo'lmayapti.");
        }
        setWalking(mc, go);
    }

    private void setWalking(Minecraft mc, boolean on) {
        if (on != walking) {
            mc.options.keyUp.setDown(on);
            walking = on;
        }
    }
}
