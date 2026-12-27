package dev.visudo.client.army;

import dev.visudo.army.Blueprint;
import dev.visudo.army.Blueprint.Cell;
import dev.visudo.army.Box;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

/**
 * Chizma quruvchi ishchi. Katakni qo'li yetadigan joydan qo'yadi. Baland joyga yetish uchun yonida vaqtinchalik ustun
 * ko'taradi (sakrab, ostiga blok qo'yib), ish tugagach ustunni olib tashlaydi. Bloklar egasining inventaridan ketadi.
 * Bino ichida yopilib qolgan ishchi yo'l topa olmasa, oxirgi chora sifatida tashqariga ko'chiriladi.
 */
final class Mason {
    private static final Block TEMP = Blocks.COARSE_DIRT;
    /** 2 = klientga yuborish, 16 = qo'shni bloklar shaklini o'zgartirmaslik (chizmadagi holat aynan saqlanadi). */
    private static final int FLAGS = 2 | 16;
    private static final int WAIT_FOR_ITEMS = 6000, PASSES = 2, GIVE_UP = 6;
    private static final double REACH = 3.8;
    private static final List<State> LIVE = new ArrayList<>();

    private Mason() {
    }

    /**
     * Borib ishlaydigan joy: {@code feet} ga yuriladi, keyin kerak bo'lsa oyoq {@code top} balandlikka chiqquncha ustun
     * quriladi. {@code to} bor bo'lsa, ustun faqat yo'l: undan bino ustidagi shu joyga o'tiladi.
     */
    private record Spot(BlockPos feet, int top, double score, BlockPos to) {
        Spot(BlockPos feet, int top, double score) {
            this(feet, top, score, null);
        }
    }

    static final class State {
        final Blueprint plan;
        private final Box part;
        private ServerLevel level;
        private List<Cell> todo;
        private List<Cell> later = new ArrayList<>();
        private int pass, failsInRow;
        private boolean placed;
        private final List<BlockPos> temp = new ArrayList<>();
        // hozirgi ustun: asosi va qo'yilgan bloklar soni
        private BlockPos base;
        private int height, wantTop, climbTicks;
        /** Chiqib bo'lmagan ustun joylari; keyingi blok qo'yilganda unutiladi. */
        private final Set<BlockPos> bad = new HashSet<>();
        private boolean descending;
        // borish
        private List<Spot> spots;
        private Spot going;
        private int goTicks;
        private boolean wentOut, laddered, leaving;
        private BlockPos out;
        private int outTicks, warps;
        // qo'yish
        private Cell current;
        private int swing, blockedTicks;
        // material
        private long waitingSince = -1, lastAsk, nextTrip;
        private Quartermaster.Trip trip;
        private boolean tripOut;
        /** Izlab topib bo'lmagan buyumlar: ularni egasidan kutamiz. */
        private final Set<Item> hopeless = new HashSet<>();

        /** Suv quyish ishi: faqat suv, lava va suvli bloklar. */
        private final boolean wet;

        State(Blueprint plan, Box part, boolean wet) {
            this.wet = wet;
            this.plan = plan;
            this.part = part;
            this.todo = plan.in(part);
            todo.removeIf(c -> {
                BlockState st = Blueprints.want(c.state()).state();
                // suvli zina quruq holda quriladi, suvi oxirida quyiladi; toza suv esa faqat quyish ishida
                return wet ? st.getFluidState().isEmpty() : st.getBlock() instanceof LiquidBlock;
            });
            order(todo);
        }

        /** Qatlam-qatlam, har qatlamda chetdan ichkariga: yopiq xona poliga avval chetdan yetiladi, keyin uning ustida turiladi. */
        private void order(List<Cell> cells) {
            Box b = plan.box;
            cells.sort(Comparator.comparingInt(Cell::y).thenComparingInt(c ->
                Math.min(Math.min(c.x() - b.x1(), b.x2() - c.x()), Math.min(c.z() - b.z1(), b.z2() - c.z()))));
        }

        int size() {
            return todo.size();
        }

        /** Yo'l qidiruvchi kovlab o'tmasligi kerak bo'lgan joylar: qurilayotgan bino va ustunlar. */
        boolean keep(BlockPos p) {
            return plan.box.contains(p.getX(), p.getY(), p.getZ()) || temp.contains(p);
        }
    }

    // ---- vaqtinchalik ustunlar ----

    /** Egasi ishni tashlagan (o'lgan, boshqa buyruq olgan, missiyasi bekor qilingan) ustunlarni olib tashlaydi. */
    static void sweep(Collection<Unit> units) {
        if (LIVE.isEmpty()) return;
        LIVE.removeIf(s -> {
            for (Unit u : units) if (u.work != null && u.work.mason == s && u.bot != null) return false;
            clearTemp(s);
            Quartermaster.release(s.trip);
            return true;
        });
    }

    static void sweepAll() {
        for (State s : LIVE) clearTemp(s);
        LIVE.clear();
    }

    private static void clearTemp(State s) {
        for (int i = s.temp.size() - 1; i >= 0; i--) removeTemp(s, s.temp.get(i));
        s.temp.clear();
        s.base = null;
        s.height = 0;
        s.descending = false;
    }

    private static void removeTemp(State s, BlockPos p) {
        if (s.level != null && s.level.getBlockState(p).is(TEMP)) {
            s.level.setBlock(p, Blocks.AIR.defaultBlockState(), FLAGS);
            for (Direction d : Direction.values()) { // ustun to'sib qo'ygan suv yana oqadi
                BlockPos n = p.relative(d);
                var fluid = s.level.getFluidState(n);
                if (!fluid.isEmpty()) s.level.scheduleTick(n, fluid.getType(), 1);
            }
        }
    }

    // ---- bir tick ----

    static void tick(Unit u, Worker.Task t, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        State s = t.mason;
        if (s.level == null) {
            s.level = lv;
            LIVE.add(s);
        }
        if (s.out != null) {
            goOut(u, s, m, lv, now);
        } else if (s.descending) {
            descend(s, m, now);
        } else if (s.trip != null) {
            travel(u, s, m, lv, now);
        } else if (s.base != null && s.base.getY() + s.height < s.wantTop) {
            climb(u, s, m, lv);
        } else {
            build(u, t, s, m, lv, owner, now);
        }
        if (u.work == t) Worker.report(t, now);
    }

    private static void build(Unit u, Worker.Task t, State s, Bot m, ServerLevel lv, ServerPlayer owner, long now) {
        if (s.going != null) {
            walk(u, s, m, lv, now);
            return;
        }
        Map<Item, Integer> stock = new HashMap<>();
        if (s.current == null || !Worker.inReach(m, pos(s.current)) || !ready(lv, s.current)) {
            Set<String> missing = new TreeSet<>();
            Cell next = pick(t, s, m, lv, owner, stock, missing);
            if (next != s.current) s.swing = 0;
            s.current = next;
            if (next == null) {
                nothingToDo(u, t, s, m, lv, owner, now, missing);
                return;
            }
            if (!Worker.inReach(m, pos(next))) {
                approach(u, s, m, lv, next, now);
                return;
            }
        }
        m.getNavigation().stop();
        place(u, t, s, m, lv, owner, s.current);
    }

    private static BlockPos pos(Cell c) {
        return new BlockPos(c.x(), c.y(), c.z());
    }

    private static boolean ready(ServerLevel lv, Cell c) {
        BlockPos p = pos(c);
        BlockState st = lv.getBlockState(p);
        if (st.is(Blueprints.want(c.state()).state().getBlock())) return !st.getFluidState().isSource(); // ichiga suv quyiladi
        return (st.isAir() || st.canBeReplaced()) && supported(lv, p, Blueprints.want(c.state()).state());
    }

    /** Mash'ala, eshik kabi bloklar suyanchiqsiz, qum esa tagi bo'shligida turmaydi. */
    private static boolean supported(ServerLevel lv, BlockPos p, BlockState want) {
        if (want.getBlock() instanceof FallingBlock && FallingBlock.isFree(lv.getBlockState(p.below()))) return false;
        return want.canSurvive(lv, p);
    }

    /**
     * Keyingi katak: eng pastki qatlamdagi birinchi qo'yish mumkin bo'lgani, lekin turgan joydan yetadigani bo'lsa, o'sha.
     * Ustunda yoki bino tashqarisida turgan ishchi yuqoriroq qatlamni ham oladi, chunki u yerda o'zini qamab qo'ymaydi.
     */
    private static Cell pick(Worker.Task t, State s, Bot m, ServerLevel lv, ServerPlayer owner, Map<Item, Integer> stock, Set<String> missing) {
        boolean free = s.base != null || !inside(s.plan.box, m.getX(), m.getZ());
        Cell first = null, near = null;
        List<Cell> keep = new ArrayList<>(s.todo.size());
        for (Cell c : s.todo) {
            BlockPos p = pos(c);
            if (near != null || (first != null && !Worker.inReach(m, p))) {
                keep.add(c);
                continue;
            }
            if (lv.isOutsideBuildHeight(p.getY())) {
                t.skipped++;
                continue;
            }
            if (!lv.hasChunkAt(p)) { // ishchi yaqinlashgach yuklanadi
                keep.add(c);
                if (first == null) first = c;
                continue;
            }
            Blueprints.Want want = Blueprints.want(c.state());
            BlockState st = lv.getBlockState(p);
            boolean pour = s.wet && !(want.state().getBlock() instanceof LiquidBlock);
            if (s.wet ? st.getFluidState().isSource() && st.is(want.state().getBlock()) : st.is(want.state().getBlock())) {
                t.done++;
                continue;
            }
            if (pour ? !st.is(want.state().getBlock()) : !st.isAir() && !st.canBeReplaced() && !s.temp.contains(p)) {
                t.skipped++;
                continue;
            }
            keep.add(c);
            Item item = pour ? Items.WATER_BUCKET : want.item();
            if (stock.computeIfAbsent(item, i -> count(owner, i)) < (pour ? 1 : want.cost())) {
                missing.add(BuiltInRegistries.ITEM.getKey(item).getPath());
                continue;
            }
            if (!pour && !supported(lv, p, want.state())) continue;
            if (first == null) first = c;
            if ((free || c.y() == first.y()) && Worker.inReach(m, p)) near = c;
        }
        s.todo = keep;
        return near != null ? near : first;
    }

    private static void nothingToDo(Unit u, Worker.Task t, State s, Bot m, ServerLevel lv, ServerPlayer owner, long now, Set<String> missing) {
        if (!missing.isEmpty()) {
            if (ArmyHub.autoGather() && owner != null && now >= s.nextTrip) {
                s.nextTrip = now + 40;
                Map<Item, Integer> need = need(s, lv, owner);
                need.keySet().removeAll(s.hopeless);
                s.trip = Quartermaster.assign(u, m, lv, need, s.plan);
                if (s.trip != null) {
                    ArmyHub.say(u.name + " " + BuiltInRegistries.ITEM.getKey(s.trip.item).getPath() + " (" + s.trip.amount + ") topgani ketdi");
                    return;
                }
            }
            u.label = "Material kutmoqda";
            if (s.waitingSince < 0) s.waitingSince = now;
            if (now - s.waitingSince > WAIT_FOR_ITEMS) {
                ArmyHub.jobFailed(u, "material yetarli emas: " + String.join(", ", missing), true);
                u.idleHere();
            } else if (s.lastAsk == 0 || now - s.lastAsk > 1200) {
                s.lastAsk = now;
                ArmyHub.say(u.name + ": yetishmayapti: " + String.join(", ", missing) + ". Inventarga soling, davom etaman");
            }
            return;
        }
        if (!s.later.isEmpty() || !s.todo.isEmpty()) {
            nextPass(t, s);
            return;
        }
        if (s.base != null) {
            s.descending = true;
            return;
        }
        if (!s.leaving && inside(s.plan.box, m.getX(), m.getZ())) {
            s.leaving = true;
            s.out = outside(m, s, null);
            s.outTicks = 0;
            if (s.out != null) return;
        }
        clearTemp(s);
        Worker.finish(u, t);
    }

    /** Butun chizmaga hali yetishmayotgan buyumlar. */
    private static Map<Item, Integer> need(State s, ServerLevel lv, ServerPlayer owner) {
        Map<Item, Integer> need = new java.util.LinkedHashMap<>();
        for (Cell c : s.plan.cells()) {
            Blueprints.Want w = Blueprints.want(c.state());
            BlockPos p = pos(c);
            if (w.state().getBlock() instanceof LiquidBlock || (lv.hasChunkAt(p) && lv.getBlockState(p).is(w.state().getBlock()))) continue;
            BlockPos half = Blueprints.otherHalf(p, w.state());
            if (half != null && s.plan.at(half.getX(), half.getY(), half.getZ()) != null && half.compareTo(p) < 0) continue;
            need.merge(w.item(), w.cost(), Integer::sum);
        }
        need.replaceAll((item, n) -> n - count(owner, item));
        need.values().removeIf(n -> n <= 0);
        return need;
    }

    /** Material sayohati: avval ustundan va binodan chiqadi, keyin topib keladi. */
    private static void travel(Unit u, State s, Bot m, ServerLevel lv, long now) {
        if (s.base != null) {
            s.descending = true;
            return;
        }
        if (!s.tripOut && inside(s.plan.box, m.getX(), m.getZ())) {
            s.tripOut = true;
            s.out = outside(m, s, null);
            s.outTicks = 0;
            if (s.out != null) return;
        }
        Quartermaster.Result r = Quartermaster.tick(u, m, lv, s.trip, now);
        if (r == Quartermaster.Result.WORKING) return;
        if (r == Quartermaster.Result.IMPOSSIBLE) s.hopeless.add(s.trip.item);
        Quartermaster.release(s.trip);
        s.trip = null;
        s.tripOut = false;
        s.waitingSince = -1;
        s.spots = null;
        s.goTicks = 0;
        m.getNavigation().stop();
    }

    private static void nextPass(Worker.Task t, State s) {
        s.todo.addAll(s.later); // hali sinalmaganlari oldinda, yetib bo'lmaganlari oxirida turadi
        s.later = new ArrayList<>();
        s.failsInRow = 0;
        // Taslim bo'lish faqat bitta ham blok qo'yilmagan aylanishlardan keyin.
        s.pass = s.placed ? 0 : s.pass + 1;
        s.placed = false;
        if (s.pass > PASSES) {
            t.skipped += s.todo.size();
            s.todo = new ArrayList<>();
        }
    }

    private static void postpone(State s, Cell c) {
        s.todo.remove(c);
        s.later.add(c);
        s.current = null;
        s.spots = null;
        s.going = null;
        s.wentOut = false;
        s.laddered = false;
        s.blockedTicks = 0;
        if (++s.failsInRow >= GIVE_UP) { // atrofdagi hamma narsa yetib bo'lmaydigan: qolganini keyingi aylanishga
            s.later.addAll(0, s.todo);
            s.todo = new ArrayList<>();
        }
    }

    // ---- blok qo'yish ----

    private static void place(Unit u, Worker.Task t, State s, Bot m, ServerLevel lv, ServerPlayer owner, Cell c) {
        BlockPos p = pos(c);
        u.label = dev.visudo.army.OrderKind.BUILD.title;
        m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        if (!lv.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty()) {
            if (++s.blockedTicks > 60) postpone(s, c);
            return;
        }
        if (++s.swing == 1) m.swing(InteractionHand.MAIN_HAND);
        if (s.swing < 4) return;
        s.swing = 0;
        s.current = null;
        Blueprints.Want want = Blueprints.want(c.state());
        if (s.wet) {
            if (!pour(owner, want)) return;
            lv.setBlock(p, want.state(), 3); // suv oqib, qo'shnilariga ta'sir qilishi kerak
        } else {
            if (!take(owner, want.item(), want.cost())) return; // keyingi tanlovda "yetishmayapti" bo'lib chiqadi
            lv.setBlock(p, dry(want.state()), FLAGS);
            fill(s.plan, p, lv, owner);
        }
        BlockPos half = Blueprints.otherHalf(p, want.state());
        if (half != null) {
            String other = s.plan.at(half.getX(), half.getY(), half.getZ());
            BlockState there = lv.getBlockState(half);
            if (other != null && Blueprints.want(other).state().is(want.state().getBlock()) && (there.isAir() || there.canBeReplaced())) {
                lv.setBlock(half, Blueprints.want(other).state(), FLAGS);
            }
        }
        m.swing(InteractionHand.MAIN_HAND);
        s.todo.remove(c);
        t.done++;
        s.placed = true;
        s.failsInRow = 0;
        s.blockedTicks = 0;
        s.waitingSince = -1;
        s.wentOut = false;
        s.laddered = false;
        s.spots = null;
        s.bad.clear();
    }

    private static BlockState dry(BlockState st) {
        return st.hasProperty(BlockStateProperties.WATERLOGGED) ? st.setValue(BlockStateProperties.WATERLOGGED, false) : st;
    }

    /** Suv chelagi bittasi yetadi (o'yinchi ham cheksiz manba yasaydi), lava chelagi esa bo'shaydi. */
    private static boolean pour(ServerPlayer owner, Blueprints.Want want) {
        if (freeSupply(owner)) return true;
        if (!want.state().is(Blocks.LAVA)) return count(owner, Items.WATER_BUCKET) > 0;
        if (!take(owner, Items.LAVA_BUCKET, 1)) return false;
        owner.getInventory().add(new ItemStack(Items.BUCKET));
        return true;
    }

    /**
     * Sandiq ichidagi narsalar va tabela matni. Narsalar tekinga paydo bo'lmaydi: egasining inventarida bori qo'yiladi
     * (ijodiy rejimda hammasi). Tabeladan faqat matn va rang olinadi: fayldagi bosiladigan buyruqlar o'tmaydi.
     */
    private static void fill(Blueprint plan, BlockPos p, ServerLevel lv, ServerPlayer owner) {
        CompoundTag tag = Blueprints.extra(plan, p);
        BlockEntity to = tag == null ? null : lv.getBlockEntity(p);
        if (to == null) return;
        BlockEntity from;
        try {
            from = BlockEntity.loadStatic(p, lv.getBlockState(p), tag, lv.registryAccess());
        } catch (RuntimeException e) {
            return;
        }
        if (from instanceof SignBlockEntity a && to instanceof SignBlockEntity b) {
            for (boolean front : new boolean[] {true, false}) {
                SignText t = a.getText(front), out = new SignText().setColor(t.getColor()).setHasGlowingText(t.hasGlowingText());
                for (int i = 0; i < 4; i++) out = out.setMessage(i, Component.literal(t.getMessage(i, false).getString()));
                b.setText(out, front);
            }
        } else if (from instanceof Container a && to instanceof Container b) {
            for (int i = 0; i < Math.min(a.getContainerSize(), b.getContainerSize()); i++) {
                ItemStack st = a.getItem(i);
                if (st.isEmpty()) continue;
                if (freeSupply(owner)) {
                    b.setItem(i, st.copy());
                } else {
                    int n = Math.min(st.getCount(), count(owner, st.getItem()));
                    if (n > 0 && take(owner, st.getItem(), n)) b.setItem(i, new ItemStack(st.getItem(), n));
                }
            }
        }
        to.setChanged();
        lv.sendBlockUpdated(p, lv.getBlockState(p), lv.getBlockState(p), 2);
    }

    /** Qurilish tugagach bloklar bir-birini "sezadi": redstone sxemalar ishga tushadi. */
    static void wake(ServerLevel lv, Blueprint plan) {
        for (Cell c : plan.cells()) {
            BlockPos p = pos(c);
            if (lv.hasChunkAt(p)) lv.updateNeighborsAt(p, lv.getBlockState(p).getBlock());
        }
    }

    private static boolean freeSupply(ServerPlayer owner) {
        return ArmyHub.unlimitedSupply() || (owner != null && owner.isCreative());
    }

    /** Ichida narsasi bor sandiq yoki nomlangan buyum material hisoblanmaydi. */
    private static boolean plain(ItemStack st, Item item) {
        return !st.isEmpty() && st.is(item) && st.getComponentsPatch().isEmpty();
    }

    static int count(ServerPlayer owner, Item item) {
        if (freeSupply(owner)) return Integer.MAX_VALUE;
        if (owner == null) return 0;
        int n = 0;
        Inventory inv = owner.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) if (plain(inv.getItem(i), item)) n += inv.getItem(i).getCount();
        for (Bot b : ArmyHub.porters()) for (int i = 0; i < 36; i++) if (plain(b.getInventory().getItem(i), item)) n += b.getInventory().getItem(i).getCount();
        return n;
    }

    private static boolean take(ServerPlayer owner, Item item, int n) {
        if (freeSupply(owner)) return true;
        if (count(owner, item) < n) return false;
        // avval ishchilar topib kelgani, keyin egasiniki
        for (Bot b : ArmyHub.porters()) n -= takeFrom(b.getInventory(), item, n);
        takeFrom(owner.getInventory(), item, n);
        return true;
    }

    private static int takeFrom(Inventory inv, Item item, int n) {
        int got = 0;
        for (int i = 0; i < inv.getContainerSize() && got < n; i++) {
            ItemStack st = inv.getItem(i);
            if (!plain(st, item)) continue;
            int k = Math.min(n - got, st.getCount());
            st.shrink(k);
            got += k;
        }
        return got;
    }

    // ---- yetib borish ----

    private static boolean inside(Box b, double x, double z) {
        return x > b.x1() - 0.3 && x < b.x2() + 1.3 && z > b.z1() - 0.3 && z < b.z2() + 1.3;
    }

    private static void approach(Unit u, State s, Bot m, ServerLevel lv, Cell c, long now) {
        u.label = "Qurishga bormoqda";
        if (Math.hypot(c.x() + 0.5 - m.getX(), c.z() + 0.5 - m.getZ()) > 36 && s.base == null) {
            Pilot.navTo(u, m, lv, c.x() + 0.5, c.y(), c.z() + 0.5, now);
            if (++s.goTicks > 900) { // material izlab juda uzoqqa ketgan va qaytish yo'li yo'q: oxirgi chora
                s.goTicks = 0;
                s.out = outside(m, s, c);
                s.outTicks = 1000;
                if (s.out == null) postpone(s, c);
            }
            return;
        }
        if (s.base != null) { // ustun yana ko'tarilsa yetadimi
            int top = topFor(c, s.base.getX(), s.base.getZ());
            int feet = s.base.getY() + s.height;
            if (top > feet && columnFree(s, lv, s.base.getX(), s.base.getZ(), feet, top)) {
                s.wantTop = top;
                s.climbTicks = 0;
                return;
            }
        }
        if (s.spots == null) s.spots = spots(s, m, lv, c);
        while (!s.spots.isEmpty()) {
            if (!Nav.reserve(lv)) return; // bu tickda yo'l qidirish limiti tugadi
            Spot go = s.spots.remove(0);
            BlockPos f = go.feet;
            if (go.top > f.getY() && taken(s, f.getX(), f.getZ())) continue; // ro'yxat tuzilgandan keyin band bo'lgan
            if (go.to != null && !m.getNavigation().connects(lv, new BlockPos(f.getX(), go.top, f.getZ()), go.to)) continue; // chiqishdan foyda yo'q
            boolean here = m.getBlockX() == f.getX() && m.getBlockZ() == f.getZ() && Math.abs(m.getY() - f.getY()) < 0.6;
            // shu yerda turibdi-yu, qo'li yetmayapti (ekin yeri bir oz past): boshqa joy kerak
            if (here && go.top <= f.getY() && Math.hypot(f.getX() + 0.5 - m.getX(), f.getZ() + 0.5 - m.getZ()) < 0.35) continue;
            if (here || m.getNavigation().moveTo(f.getX() + 0.5, f.getY(), f.getZ() + 0.5, 1.2)) {
                s.going = go;
                s.goTicks = 0;
                u.stuck.reset();
                return;
            }
            m.getNavigation().stop();
        }
        s.spots = null;
        if (s.base != null) {
            s.descending = true;
        } else if (!s.wentOut) {
            s.wentOut = true;
            s.out = outside(m, s, c);
            s.outTicks = 0;
            // tashqarida, yerda turgan bo'lsa joy almashtirish yangi yo'l ochmaydi
            if (s.out != null && !inside(s.plan.box, m.getX(), m.getZ()) && Math.abs(m.getY() - s.out.getY()) < 8 && m.getY() < s.out.getY() + 2) s.out = null;
        } else if (!s.laddered) {
            s.laddered = true;
            s.spots = ladders(s, m, lv, c);
        } else {
            postpone(s, c);
        }
    }

    private static void walk(Unit u, State s, Bot m, ServerLevel lv, long now) {
        BlockPos f = s.going.feet;
        double x = f.getX() + 0.5, z = f.getZ() + 0.5, d = Math.hypot(x - m.getX(), z - m.getZ());
        if (d < 0.35 && Math.abs(m.getY() - f.getY()) < 0.6 && m.onGround()) {
            m.getNavigation().stop();
            m.getMoveControl().halt();
            s.spots = null;
            s.base = null; // eski ustun joyida qoladi, ish oxirida olib tashlanadi
            s.height = 0;
            if (s.going.top > f.getY()) {
                s.base = f;
                s.wantTop = s.going.top;
                s.climbTicks = 0;
            }
            s.going = null;
            return;
        }
        // Yo'l nishonga bir blokcha yetmay tugaydi: oxirgi qadamlar to'g'ri yuriladi.
        if (m.getNavigation().isDone() && d < 3.0) m.getMoveControl().setWantedPosition(x, f.getY(), z, d < 0.8 ? 0.35 : 1.0);
        boolean lost = m.getNavigation().isDone() && d >= 3.0;
        if (lost || ++s.goTicks > 400 || (u.stuck.check(now, m.getX(), m.getZ()) && d > 0.35)) {
            m.getNavigation().stop();
            m.getMoveControl().halt();
            s.going = null; // ro'yxatdagi keyingi joy sinab ko'riladi
            if (s.spots == null) s.spots = new ArrayList<>();
        }
    }

    /** Shu ustundan katakka qo'l yetadigan eng past oyoq balandligi; yetmasa Integer.MIN_VALUE. */
    private static int topFor(Cell c, int x, int z) {
        double h = Math.hypot(x - c.x(), z - c.z());
        if (h < 0.9) return Integer.MIN_VALUE;
        for (int f = c.y() - 5; f <= c.y() + 1; f++) {
            if (Math.hypot(h, f + 1.62 - (c.y() + 0.5)) <= REACH) return f;
        }
        return Integer.MIN_VALUE;
    }

    /**
     * Oyoq {@code from} dan {@code top} ga chiqquncha yo'l ochiqmi. Ustun bloklari shu ishda quriladigan kataklarga tushmasligi
     * kerak; yuqoriroq qatlamlarniki bo'lsa mayli, chunki ular boshlanguncha ustun olib tashlanadi.
     */
    private static boolean columnFree(State s, ServerLevel lv, int x, int z, int from, int top) {
        for (int y = from; y <= top + 1; y++) {
            if (!open(lv, new BlockPos(x, y, z)) || (y < top && y <= s.part.y2() && s.plan.at(x, y, z) != null)) return false;
        }
        return true;
    }

    private static boolean open(ServerLevel lv, BlockPos p) {
        BlockState st = lv.getBlockState(p);
        return st.getCollisionShape(lv, p).isEmpty() && st.getFluidState().isEmpty();
    }

    /** Katakka qo'l yetadigan, turish mumkin bo'lgan joylar; yo'l borligi hali tekshirilmagan. */
    private static List<Spot> stands(State s, Bot m, ServerLevel lv, Cell c) {
        List<Spot> out = new ArrayList<>();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = c.x() + dx, z = c.z() + dz;
                if ((dx == 0 && dz == 0) || !lv.hasChunkAt(new BlockPos(x, c.y(), z))) continue;
                for (int y = c.y() - 4; y <= c.y() + 2; y++) {
                    BlockPos f = new BlockPos(x, y, z);
                    if (Math.hypot(Math.hypot(dx, dz), y + 1.62 - (c.y() + 0.5)) > REACH || !Worker.standable(lv, f)) continue;
                    double cost = inside(s.plan.box, x + 0.5, z + 0.5) ? 4 : 0;
                    if (s.plan.at(x, y, z) != null || s.plan.at(x, y + 1, z) != null) cost += 2; // keyin shu yerga ham blok keladi
                    out.add(new Spot(f, y, cost + dist(m, f)));
                }
            }
        }
        return out;
    }

    /** Katakka yetadigan joylar, avval qulaylari: shundoq turib yetadiganlari va yonida ustun kerak bo'ladiganlari. */
    private static List<Spot> spots(State s, Bot m, ServerLevel lv, Cell c) {
        List<Spot> climb = new ArrayList<>();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                int x = c.x() + dx, z = c.z() + dz, top = topFor(c, x, z);
                if (top == Integer.MIN_VALUE || !lv.hasChunkAt(new BlockPos(x, c.y(), z))) continue;
                BlockPos f = foot(s, lv, x, z, top);
                if (f == null) continue;
                climb.add(new Spot(f, top, (inside(s.plan.box, x + 0.5, z + 0.5) ? 4 : 0) + dist(m, f) + (top - f.getY()) * 0.7));
            }
        }
        List<Spot> out = new ArrayList<>(best(stands(s, m, lv, c), 3));
        out.addAll(best(climb, 4));
        out.sort(Comparator.comparingDouble(Spot::score));
        return out;
    }

    /**
     * Tom yoki yuqori qavat ustiga chiqish: katakka yetadigan joy bino ustida bo'lib, unga yerdan yo'l bo'lmasa, bino yonida
     * o'sha balandlikkacha (oraga devor tushgan bo'lsa, devor ustigacha) ustun quriladi va ustundan binoga o'tiladi.
     */
    private static List<Spot> ladders(State s, Bot m, ServerLevel lv, Cell c) {
        List<Spot> out = new ArrayList<>();
        Box b = s.plan.box;
        // Har balandlikdan bittadan nishon: katak ostidagi yopiq qavat tomning ustini to'sib qo'ymasin.
        Map<Integer, Spot> levels = new HashMap<>();
        for (Spot to : stands(s, m, lv, c)) levels.merge(to.feet.getY(), to, (p, q) -> p.score <= q.score ? p : q);
        for (Spot to : levels.values()) {
            BlockPos t = to.feet;
            List<Spot> found = new ArrayList<>();
            for (int x = Math.max(b.x1() - 1, t.getX() - 16); x <= Math.min(b.x2() + 1, t.getX() + 16); x++) {
                for (int z = Math.max(b.z1() - 1, t.getZ() - 16); z <= Math.min(b.z2() + 1, t.getZ() + 16); z++) {
                    for (int top = t.getY() - 1; top <= t.getY() + 4; top++) {
                        if (!stepOff(lv, x, top, z)) continue;
                        BlockPos f = foot(s, lv, x, z, top);
                        if (f == null) continue;
                        double cost = inside(b, x + 0.5, z + 0.5) ? 6 : 0;
                        found.add(new Spot(f, top, cost + dist(m, f) + (top - f.getY()) * 0.7 + Math.hypot(x - t.getX(), z - t.getZ()), t));
                        break;
                    }
                }
            }
            out.addAll(best(found, 3));
        }
        out.sort(Comparator.comparingDouble(Spot::score));
        return out;
    }

    /** Ustun tepasidan (oyoq {@code y} da) yonidagi tayyor blok ustiga qadam qo'ysa bo'ladimi. */
    private static boolean stepOff(ServerLevel lv, int x, int y, int z) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos q = new BlockPos(x + d.getStepX(), y, z + d.getStepZ());
            if (lv.hasChunkAt(q) && Worker.standable(lv, q)) return true;
        }
        return false;
    }

    /** Oyog'i {@code top} ga chiqadigan ustunning asosi: pastdagi birinchi mustahkam yer; ustun sig'masa null. */
    private static BlockPos foot(State s, ServerLevel lv, int x, int z, int top) {
        for (int y = top; y > top - 40 && y > lv.getMinY(); y--) {
            BlockPos f = new BlockPos(x, y, z);
            if (!open(lv, f)) return null;
            if (!lv.getBlockState(f.below()).isFaceSturdy(lv, f.below(), Direction.UP)) continue;
            return y < top && !s.bad.contains(f) && !taken(s, x, z) && columnFree(s, lv, x, z, y, top) ? f : null;
        }
        return null;
    }

    /** Boshqa ishchi shu yerda yoki yonida ustun qurayotgan bo'lsa, ikkalasi bir-birini to'sib qo'yadi. */
    private static boolean taken(State s, int x, int z) {
        for (State o : LIVE) {
            if (o == s || o.level != s.level) continue;
            BlockPos p = o.base != null ? o.base : o.going != null && o.going.top > o.going.feet.getY() ? o.going.feet : null;
            if (p != null && Math.abs(p.getX() - x) <= 1 && Math.abs(p.getZ() - z) <= 1) return true;
        }
        return false;
    }

    private static double dist(Bot m, BlockPos f) {
        return Math.hypot(f.getX() + 0.5 - m.getX(), f.getZ() + 0.5 - m.getZ()) + Math.abs(f.getY() - m.getY()) * 2;
    }

    private static List<Spot> best(List<Spot> all, int n) {
        all.sort(Comparator.comparingDouble(Spot::score));
        return all.subList(0, Math.min(n, all.size()));
    }

    // ---- ustun ----

    private static void climb(Unit u, State s, Bot m, ServerLevel lv) {
        u.label = "Balandga chiqmoqda";
        int feet = s.base.getY() + s.height;
        double x = s.base.getX() + 0.5, z = s.base.getZ() + 0.5, d = Math.hypot(x - m.getX(), z - m.getZ());
        if (++s.climbTicks > 60 || d > 1.5 || m.getY() < feet - 1.0) { // itarib yuborildi yoki ustida biror narsa bor
            s.bad.add(s.base);
            s.descending = true;
            return;
        }
        if (m.onGround()) {
            if (d > 0.18) {
                m.getMoveControl().setWantedPosition(x, m.getY(), z, 0.35);
            } else {
                m.getMoveControl().halt();
                m.hop = true;
            }
            return;
        }
        BlockPos p = new BlockPos(s.base.getX(), feet, s.base.getZ());
        if (m.getY() < feet + 1.0 || !open(lv, p) || !lv.getEntitiesOfClass(LivingEntity.class, new AABB(p)).isEmpty()) return;
        lv.setBlock(p, TEMP.defaultBlockState(), FLAGS);
        m.swing(InteractionHand.MAIN_HAND);
        s.temp.add(p);
        s.height++;
        s.climbTicks = 0;
    }

    /** Ustunni ustidan boshlab kovlab, yerga tushadi. */
    private static void descend(State s, Bot m, long now) {
        if (s.height <= 0 || s.base == null) {
            s.base = null;
            s.height = 0;
            s.descending = false;
            s.spots = null;
            return;
        }
        if (now % 3 != 0 || !m.onGround()) return; // har blokdan keyin oyog'i yerga tegadi: bir yo'la tushsa, zarar oladi
        BlockPos p = s.base.above(s.height - 1);
        m.getLookControl().setLookAt(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
        m.swing(InteractionHand.MAIN_HAND);
        removeTemp(s, p);
        s.temp.remove(p);
        s.height--;
    }

    // ---- tashqariga chiqish ----

    /** Maydon chetidan ikki blok narida, {@code c} ga (yo'q bo'lsa ishchiga) eng yaqin turish joyi; topilmasa null. */
    private static BlockPos outside(Bot m, State s, Cell c) {
        Box b = s.plan.box;
        double cx = c == null ? m.getX() : c.x() + 0.5, cz = c == null ? m.getZ() : c.z() + 0.5;
        BlockPos best = null;
        double bd = Double.MAX_VALUE;
        for (int x = b.x1() - 2; x <= b.x2() + 2; x++) {
            for (int z = b.z1() - 2; z <= b.z2() + 2; z++) {
                if (x != b.x1() - 2 && x != b.x2() + 2 && z != b.z1() - 2 && z != b.z2() + 2) continue;
                double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                if (d >= bd) continue;
                for (int y = b.y1() + 3; y >= b.y1() - 8; y--) {
                    BlockPos f = new BlockPos(x, y, z);
                    if (!s.level.hasChunkAt(f) || !Worker.standable(s.level, f)) continue;
                    best = f;
                    bd = d;
                    break;
                }
            }
        }
        return best;
    }

    private static void goOut(Unit u, State s, Bot m, ServerLevel lv, long now) {
        u.label = "Binodan chiqmoqda";
        BlockPos f = s.out;
        double d = Math.hypot(f.getX() + 0.5 - m.getX(), f.getZ() + 0.5 - m.getZ());
        if (d < 1.2 && Math.abs(m.getY() - f.getY()) < 1.5) {
            s.out = null;
            s.spots = null;
            m.getNavigation().stop();
            return;
        }
        if (s.outTicks == 0) {
            if (!Nav.reserve(lv)) return;
            if (!m.getNavigation().moveTo(f.getX() + 0.5, f.getY(), f.getZ() + 0.5, 1.2)) s.outTicks = 1000;
        }
        if (++s.outTicks > 300 || m.getNavigation().isDone()) {
            m.warp(lv, f.getX() + 0.5, f.getY(), f.getZ() + 0.5);
            s.warps++;
            s.out = null;
            s.spots = null;
        }
    }

    /** Ishchilar o'tib ochiq qoldirgan eshik va darvozalarni chizmadagi holatiga qaytaradi. */
    static void closeDoors(ServerLevel lv, Blueprint plan) {
        for (Cell c : plan.cells()) {
            BlockPos p = pos(c);
            BlockState want = Blueprints.want(c.state()).state();
            if (!Gate.handy(want) || !lv.hasChunkAt(p)) continue;
            BlockState have = lv.getBlockState(p);
            if (have.is(want.getBlock()) && have != want && have.setValue(BlockStateProperties.OPEN, want.getValue(BlockStateProperties.OPEN)) == want) {
                lv.setBlock(p, want, FLAGS);
            }
        }
    }

    static String debug(State s) {
        return (s.trip == null ? "" : " trip=" + s.trip.debug()) + " todo=" + s.todo.size() + " later=" + s.later.size() + " pass=" + s.pass + " warps=" + s.warps + " temp=" + s.temp.size() + " h=" + s.height + "/" + s.wantTop
            + " going=" + (s.going == null ? "-" : s.going.feet.toShortString().replace(",", " ")) + " y=" + (s.current == null ? "-" : Mth.floor(s.current.y()));
    }
}
