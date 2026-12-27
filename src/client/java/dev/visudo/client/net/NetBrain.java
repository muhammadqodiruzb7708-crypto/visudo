package dev.visudo.client.net;

import dev.visudo.core.Pathfinder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Tarmoq botining miyasi: ergashadi, moblardan himoya qiladi, ovqat topib yeydi, blok yig'adi. O'yinchilarga hech qachon hujum qilmaydi. */
final class NetBrain {
    enum Order {
        FOLLOW("Ortingizdan yurmoqda"), STAY("Shu yerda turibdi"), GATHER("Blok yig'moqda"), GIVE("Narsalarni olib kelmoqda");

        final String title;

        Order(String title) {
            this.title = title;
        }
    }

    /** Bir tickda butun guruh uchun yo'l qidirish vaqti (ns); ortig'i keyingi ticklarga qarz bo'lib qoladi. */
    private static final long NANOS_PER_TICK = 3_000_000L;
    private static final double REACH = 4.3, HIT = 2.9;
    private static long debt;

    private final NetBot bot;
    private final int number;
    Order order = Order.FOLLOW;
    /** Himoya: yaqin kelgan yovuz moblar uriladi. */
    boolean guard = true;
    String label = "";
    Block wanted;
    private Vec3 post;
    // yurish
    private List<Pathfinder.Node> path = List.of();
    private int idx, plannedAt = -100, stuckAt;
    private boolean wide;
    private double stuckX, stuckY, stuckZ, goalX, goalY, goalZ;
    // jang va ovqat
    private int hitAt, eatUntil, eatSlot = -1, tidyAt, deadAt;
    // kovlash
    private BlockPos digging, target, stand;
    private float progress;
    private final Set<Long> bad = new HashSet<>();
    private int targetAt, wantItem = -1, wantSince, giveSince, giveRounds, thrownAt = -100;

    NetBrain(NetBot bot, int number) {
        this.bot = bot;
        this.number = number;
    }

    static void payDebt() {
        debt = Math.max(0, debt - NANOS_PER_TICK);
    }

    void give(Order o) {
        order = o;
        stopDigging();
        target = null;
        bad.clear();
        path = List.of();
        post = bot.body.pos();
        giveSince = bot.ticks;
        giveRounds = 0;
    }

    /** {@code owner}: egasining joyi yoki null (boshqa olamda). */
    void tick(Vec3 owner) {
        int now = bot.ticks;
        if (bot.health <= 0) {
            label = "Halok bo'ldi, qaytadan tug'iladi";
            stopDigging();
            path = List.of();
            if (++deadAt % 30 == 20) bot.respawn();
            return;
        }
        deadAt = 0;
        if (eating(now)) return;
        if (now >= tidyAt) tidy(now);
        if (guard && fight(now)) return;
        if (hungry(now)) return;
        label = order.title;
        switch (order) {
            case FOLLOW -> {
                if (owner == null) {
                    label = "Siz boshqa olamdasiz, kutmoqda";
                    return;
                }
                double a = number * 2.399963, ring = 2.5;
                double d = Math.hypot(owner.x - bot.body.x, owner.z - bot.body.z);
                if (d > 4.5 || Math.abs(owner.y - bot.body.y) > 3) walk(owner.x + Math.cos(a) * ring, owner.y, owner.z + Math.sin(a) * ring, now);
                else idle(owner);
            }
            case STAY -> {
                if (post != null && post.distanceTo(bot.body.pos()) > 2) walk(post.x, post.y, post.z, now);
            }
            case GATHER -> gather(now);
            case GIVE -> {
                if (owner == null) return;
                if (now - giveSince < 160 && pickUp(now, 8)) return; // yerda qolganini ham oladi
                // pastdan yoki tepadan otilgan narsa egasiga yetmaydi: uning yoniga, bir tekislikka chiqadi (yo'l bo'lmasa, yaqinidan otadi)
                double away = owner.distanceTo(bot.body.pos());
                boolean beside = Math.abs(owner.y - bot.body.y) < 1.1 && away < 1.9;
                if (!beside && (away > 5 || now - giveSince < 500)) {
                    walk(owner.x, owner.y, owner.z, now);
                    return;
                }
                bot.body.look(owner.x, owner.y, owner.z); // oyog'i ostiga: uzoqqa otilgani qiyalikdan dumalab ketadi
                if (now % 4 != 0) return;
                for (int i = 9; i < 45; i++) {
                    if (bot.bag[i].isEmpty() || keep(bot.bag[i])) continue;
                    bot.click(i, 1, ClickType.THROW);
                    bot.bag[i] = ItemStack.EMPTY;
                    thrownAt = now;
                    return;
                }
                if (now - thrownAt < 60) return; // egasi olib bo'lguncha kutadi
                if (giveRounds < 3 && missed(owner)) { // chetga tushib qolganini terib, yana beradi
                    giveRounds++;
                    giveSince = now;
                    bad.clear();
                    return;
                }
                give(Order.FOLLOW);
            }
        }
    }

    private boolean missed(Vec3 owner) {
        for (NetBot.Seen e : bot.seen.values()) if (e.type == EntityType.ITEM && e.dist(bot.body) < 8 && owner.distanceTo(new Vec3(e.x, e.y, e.z)) > 1.2) return true;
        return false;
    }

    private void idle(Vec3 owner) {
        path = List.of();
        if (bot.ticks % 40 < 5) bot.body.look(owner.x, owner.y + 1.5, owner.z);
    }

    // ---- yurish ----

    private void walk(double x, double y, double z, int now) {
        NetBody b = bot.body;
        boolean moved = Math.abs(x - goalX) > 2 || Math.abs(y - goalY) > 2 || Math.abs(z - goalZ) > 2;
        if ((idx >= path.size() || (moved && now - plannedAt > 10) || now - plannedAt > 100) && now - plannedAt > 5 && debt == 0) {
            goalX = x;
            goalY = y;
            goalZ = z;
            plan(now);
        }
        follow(now);
    }

    private void plan(int now) {
        NetBody b = bot.body;
        long t0 = System.nanoTime();
        plannedAt = now;
        double d = Math.hypot(goalX - b.x, goalZ - b.z), k = d > 40 ? 40 / d : 1;
        NetWorld.Terrain t = new NetWorld.Terrain(bot.world);
        Pathfinder.Node from = new Pathfinder.Node(Mth.floor(b.x), Mth.floor(b.y + 0.5), Mth.floor(b.z));
        int gx = Mth.floor(b.x + (goalX - b.x) * k), gz = Mth.floor(b.z + (goalZ - b.z) * k);
        int gy = k < 1 || !Pathfinder.standable(t, gx, Mth.floor(goalY + 0.05), gz) ? Integer.MIN_VALUE : Mth.floor(goalY + 0.05);
        // tog' yonbag'rida eng yaqin nuqta boshi berk joy bo'lishi mumkin: shunda kengroq izlaydi
        Pathfinder.Result found = Pathfinder.find(t, from, gx, gy, gz, wide ? 14000 : 3000);
        path = found.path();
        wide = !found.complete() && path.size() < 4 && !wide;
        idx = 1;
        debt += System.nanoTime() - t0;
        stuckAt = now;
        stuckX = b.x;
        stuckY = b.y;
        stuckZ = b.z;
    }

    private void follow(int now) {
        NetBody b = bot.body;
        while (idx < path.size()) {
            Pathfinder.Node n = path.get(idx);
            if (Math.hypot(n.x() + 0.5 - b.x, n.z() + 0.5 - b.z) < (idx == path.size() - 1 ? 0.3 : 0.45) && Math.abs(n.y() - b.y) < 1.2) idx++;
            else break;
        }
        if (idx >= path.size()) return;
        Pathfinder.Node n = path.get(idx);
        openDoor(n);
        steer(n.x() + 0.5, n.y(), n.z() + 0.5, path.size() - idx > 5);
        if (now - stuckAt >= 40) {
            boolean stuck = Math.abs(b.x - stuckX) + Math.abs(b.y - stuckY) + Math.abs(b.z - stuckZ) < 0.6;
            stuckAt = now;
            stuckX = b.x;
            stuckY = b.y;
            stuckZ = b.z;
            if (stuck) {
                b.jump = true;
                path = List.of();
            }
        }
    }

    private void steer(double x, double y, double z, boolean run) {
        NetBody b = bot.body;
        b.look(x, b.y + NetBody.EYE, z);
        b.forward = 1;
        b.sprint = run;
        if (b.onGround && y > b.y + 0.6 && b.bumped) b.jump = true;
        if (b.onGround && y > b.y + 0.6 && Math.hypot(x - b.x, z - b.z) < 1.2) b.jump = true;
        if (b.onGround && Math.hypot(x - b.x, z - b.z) > 1.5 && gapAhead()) b.jump = true;
        if (b.inWater && y >= b.y - 0.4) b.jump = true;
        if (b.climbing && y > b.y + 0.1) b.jump = true;
    }

    /** Oldingi qadam ostida yer yo'q: bir blokli bo'shliqdan sakrash kerak. */
    private boolean gapAhead() {
        NetBody b = bot.body;
        double r = Math.toRadians(b.yaw);
        BlockPos p = BlockPos.containing(b.x - Math.sin(r) * 0.6, b.y - 0.5, b.z + Math.cos(r) * 0.6);
        return bot.world.getBlockState(p).getCollisionShape(bot.world, p).isEmpty();
    }

    private void openDoor(Pathfinder.Node n) {
        if (bot.ticks % 8 != 0) return;
        BlockPos p = new BlockPos(n.x(), n.y(), n.z());
        BlockState s = bot.world.getBlockState(p);
        if (NetWorld.openable(s) && !s.getValue(BlockStateProperties.OPEN) && Vec3.atCenterOf(p).distanceTo(bot.body.eye()) < 3) bot.useOn(p, Direction.UP);
    }

    // ---- jang ----

    private boolean fight(int now) {
        NetBot.Seen foe = null;
        double best = 12;
        for (NetBot.Seen e : bot.seen.values()) {
            if (!hostile(e.type)) continue;
            double d = e.dist(bot.body);
            if (d < best && (d < 4 || sees(e))) {
                best = d;
                foe = e;
            }
        }
        if (foe == null) return false;
        label = "Moblardan himoya qilmoqda";
        stopDigging();
        hunt(foe, now);
        return true;
    }

    /** Yaqinlashadi va qurol tayyor bo'lganda uradi. */
    private void hunt(NetBot.Seen e, int now) {
        NetBody b = bot.body;
        int w = bestWeapon();
        if (w >= 0 && bot.hand() != bot.bag[w]) bot.hold(w, 0);
        double d = e.dist(b);
        boolean creeper = e.type == EntityType.CREEPER;
        if (d > HIT || !sees(e)) {
            if (Math.abs(e.y - b.y) < 1.5 && d < 6 && sees(e)) steer(e.x, b.y, e.z, true);
            else walk(e.x, e.y, e.z, now);
        } else if (creeper && now - hitAt < cooldown() - 3) { // zarbalar orasida orqaga chekinadi
            b.look(e.x, e.y + 1, e.z);
            b.forward = -1;
            return;
        }
        if (d <= HIT + 0.3 && now - hitAt >= cooldown()) {
            b.look(e.x, e.y + e.type.getHeight() * 0.6, e.z);
            bot.attack(e);
            hitAt = now;
        }
    }

    private static boolean hostile(EntityType<?> t) {
        return t.getCategory() == MobCategory.MONSTER && t != EntityType.ENDERMAN && t != EntityType.ZOMBIFIED_PIGLIN && t != EntityType.PIGLIN
            && t != EntityType.GHAST && t != EntityType.PHANTOM && t != EntityType.WARDEN;
    }

    private boolean sees(NetBot.Seen e) {
        Vec3 to = new Vec3(e.x, e.y + e.type.getHeight() * 0.6, e.z);
        return bot.world.clip(new ClipContext(bot.body.eye(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private static double modifier(ItemStack s, boolean speed) {
        double[] sum = new double[1];
        s.forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> {
            if (attr.is(speed ? Attributes.ATTACK_SPEED : Attributes.ATTACK_DAMAGE)) sum[0] += mod.amount();
        });
        return sum[0];
    }

    private int cooldown() {
        return (int) Math.ceil(20 / Math.max(0.5, 4 + modifier(bot.hand(), true))) + 1;
    }

    private int bestWeapon() {
        int best = -1;
        double top = 4;
        for (int i = 9; i < 45; i++) {
            ItemStack s = bot.bag[i];
            if (s.isEmpty()) continue;
            double dps = (1 + modifier(s, false)) * Math.min(4, 4 + modifier(s, true));
            if (dps > top + 0.01) {
                top = dps;
                best = i;
            }
        }
        return best;
    }

    // ---- ovqat ----

    private static int foodValue(ItemStack s) {
        var f = s.get(DataComponents.FOOD);
        if (f == null || s.is(Items.PUFFERFISH) || s.is(Items.POISONOUS_POTATO) || s.is(Items.SPIDER_EYE) || s.is(Items.CHORUS_FRUIT) || s.is(Items.SUSPICIOUS_STEW)) return 0;
        if (s.is(Items.ROTTEN_FLESH) || s.is(Items.CHICKEN)) return 1; // boshqa hech narsa bo'lmasa
        return 1 + f.nutrition();
    }

    private int foodSlot() {
        int best = -1, top = 0;
        for (int i = 9; i < 45; i++) {
            int v = foodValue(bot.bag[i]);
            if (v > top) {
                top = v;
                best = i;
            }
        }
        return best;
    }

    private boolean eating(int now) {
        if (eatSlot < 0) return false;
        label = "Ovqatlanmoqda";
        if (now < eatUntil) return true;
        bot.release();
        eatSlot = -1;
        return false;
    }

    private boolean hungry(int now) {
        boolean want = bot.food <= 14 || (bot.food < 20 && bot.health < 14);
        if (!want) return false;
        int slot = foodSlot();
        if (slot >= 0) {
            stopDigging();
            bot.hold(slot, 8);
            bot.use();
            eatSlot = slot;
            eatUntil = now + 36;
            return true;
        }
        NetBot.Seen prey = null;
        for (NetBot.Seen e : bot.seen.values()) {
            if (e.type != EntityType.COW && e.type != EntityType.PIG && e.type != EntityType.SHEEP && e.type != EntityType.CHICKEN && e.type != EntityType.RABBIT
                && e.type != EntityType.MOOSHROOM) continue;
            if (e.dist(bot.body) < 40 && (prey == null || e.dist(bot.body) < prey.dist(bot.body))) prey = e;
        }
        if (pickUp(now, 10)) return true;
        if (prey == null) return false;
        label = "Ovqat izlab ov qilmoqda";
        hunt(prey, now);
        return true;
    }

    // ---- inventar ----

    /** Zirhni kiyadi (bo'sh turgan joylarga). */
    private void tidy(int now) {
        tidyAt = now + 40;
        for (int i = 9; i < 45; i++) {
            Equippable eq = bot.bag[i].get(DataComponents.EQUIPPABLE);
            if (eq == null || eq.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR || bot.bag[i].is(Items.CARVED_PUMPKIN)) continue;
            int to = switch (eq.slot()) {
                case HEAD -> 5;
                case CHEST -> 6;
                case LEGS -> 7;
                default -> 8;
            };
            if (!bot.bag[to].isEmpty()) continue;
            bot.click(i, 0, ClickType.QUICK_MOVE);
            tidyAt = now + 5;
            return;
        }
    }

    /** Egasiga beriladigan narsalar soni. */
    int load() {
        int n = 0;
        for (int i = 9; i < 45; i++) if (!bot.bag[i].isEmpty() && !keep(bot.bag[i])) n += bot.bag[i].getCount();
        return n;
    }

    private static boolean keep(ItemStack s) {
        return s.isDamageableItem() || s.get(DataComponents.FOOD) != null;
    }

    // ---- blok yig'ish ----

    private void gather(int now) {
        if (wanted == null) {
            give(Order.FOLLOW);
            return;
        }
        if (digging == null && pickUp(now, 8)) return;
        if (target != null && !bot.world.getBlockState(target).is(wanted)) {
            stopDigging();
            target = null;
        }
        if (target == null) {
            if (debt > 0 || now < targetAt) return;
            targetAt = now + 10;
            NetBody b = bot.body;
            looks = 200;
            target = bot.world.nearest(b.x, b.y, b.z, 3, st -> st.is(wanted), p -> !bad.contains(p.asLong()) && visible(p));
            stand = null;
            plannedAt = now - 100;
        }
        if (target == null) { // ko'rinmayapti: atrofni aylana bo'ylab kezib qidiradi
            search(now);
            return;
        }
        searchTurn = 0;
        BlockHitResult hit = view(target);
        if (hit != null && bot.body.onGround) {
            path = List.of();
            dig(target, hit);
            return;
        }
        stopDigging();
        if (stand == null) {
            if (debt > 0) return;
            stand = standFor(target);
            if (stand == null) {
                bad.add(target.asLong());
                target = null;
                return;
            }
            goalX = stand.getX() + 0.5;
            goalY = stand.getY();
            goalZ = stand.getZ() + 0.5;
            plan(now);
            targetAt = now;
        }
        walk(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, now);
        if (now - targetAt > 200 || (idx >= path.size() && now - plannedAt > 5 && view(target) == null)) {
            bad.add(target.asLong());
            target = null;
        }
    }

    private int looks, searchTurn, searchAt;
    private double searchX, searchZ, fromX, fromZ;

    private void search(int now) {
        NetBody b = bot.body;
        if (searchTurn == 0) {
            fromX = b.x;
            fromZ = b.z;
        }
        if (searchTurn > 24) {
            label = "Yaqinda bunday blok topilmadi";
            return;
        }
        if (searchTurn == 0 || Math.hypot(b.x - searchX, b.z - searchZ) < 3 || now - searchAt > 260) {
            double a = searchTurn++ * 2.4, r = 10 + searchTurn * 2;
            searchX = fromX + Math.cos(a) * r;
            searchZ = fromZ + Math.sin(a) * r;
            searchAt = now;
        }
        label = "Blok qidirmoqda";
        walk(searchX, b.y, searchZ, now);
    }

    /** Blokning biror yuzi botning ko'ziga ko'rinib turibdimi: tosh ichidagi yoki devor ortidagisini bot bilmaydi. */
    private boolean visible(BlockPos p) {
        Vec3 eye = bot.body.eye(), c = Vec3.atCenterOf(p);
        for (Direction d : Direction.values()) {
            BlockPos q = p.relative(d);
            if (bot.world.getBlockState(q).isSolidRender() || (c.x - eye.x) * d.getStepX() + (c.y - eye.y) * d.getStepY() + (c.z - eye.z) * d.getStepZ() > -0.45) continue;
            if (looks-- <= 0) return false;
            Vec3 at = c.add(d.getStepX() * 0.49, d.getStepY() * 0.49, d.getStepZ() * 0.49);
            BlockHitResult hit = bot.world.clip(new ClipContext(eye, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(p)) return true;
        }
        return false;
    }

    /** Turgan joydan blok ko'rinib, qo'l yetsa - uning ko'ringan yuzi. */
    private BlockHitResult view(BlockPos p) {
        return view(bot.body.eye(), p);
    }

    private BlockHitResult view(Vec3 eye, BlockPos p) {
        for (Direction d : Direction.values()) {
            Vec3 at = Vec3.atCenterOf(p).add(d.getStepX() * 0.45, d.getStepY() * 0.45, d.getStepZ() * 0.45);
            if (at.distanceTo(eye) > REACH) continue;
            BlockHitResult hit = bot.world.clip(new ClipContext(eye, at.add(at.subtract(eye).normalize().scale(0.2)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p)) return hit;
        }
        return null;
    }

    private BlockPos standFor(BlockPos p) {
        long t0 = System.nanoTime();
        NetWorld.Terrain t = new NetWorld.Terrain(bot.world);
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos f : BlockPos.betweenClosed(p.offset(-3, -5, -3), p.offset(3, 2, 3))) {
            if (Pathfinder.standable(t, f.getX(), f.getY(), f.getZ()) && !t.wet(f.getX(), f.getY(), f.getZ())
                && view(new Vec3(f.getX() + 0.5, f.getY() + NetBody.EYE, f.getZ() + 0.5), p) != null) spots.add(f.immutable());
        }
        spots.sort(Comparator.comparingDouble(f -> f.distToCenterSqr(bot.body.x, bot.body.y, bot.body.z)));
        Pathfinder.Node from = new Pathfinder.Node(Mth.floor(bot.body.x), Mth.floor(bot.body.y + 0.5), Mth.floor(bot.body.z));
        BlockPos out = null;
        for (BlockPos f : spots.subList(0, Math.min(3, spots.size()))) {
            if (!Pathfinder.find(t, from, f.getX(), f.getY(), f.getZ(), 2500).complete()) continue;
            out = f;
            break;
        }
        debt += System.nanoTime() - t0;
        return out;
    }

    private void dig(BlockPos p, BlockHitResult hit) {
        BlockState st = bot.world.getBlockState(p);
        bot.body.look(hit.getLocation().x, hit.getLocation().y, hit.getLocation().z);
        if (!p.equals(digging)) {
            stopDigging();
            int tool = bestTool(st);
            if (tool >= 0) bot.hold(tool, 1);
            digging = p;
            progress = 0;
            bot.dig(Action.START_DESTROY_BLOCK, p, hit.getDirection());
        }
        if (bot.ticks % 5 == 0) bot.swing();
        progress += speed(bot.hand(), st, p);
        if (progress >= 1) {
            bot.dig(Action.STOP_DESTROY_BLOCK, p, hit.getDirection());
            progress = -2; // server tasdig'ini kutadi; kelmasa qaytadan boshlaydi
        } else if (progress < -1) {
            progress += 0.05f;
            if (progress >= -1.05f) digging = null;
        }
    }

    private float speed(ItemStack tool, BlockState st, BlockPos p) {
        float hard = st.getDestroySpeed(bot.world, p);
        if (hard < 0 || progress < -1) return 0;
        if (hard == 0) return 1;
        boolean right = !st.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(st);
        return Math.max(1, tool.getDestroySpeed(st)) / hard / (right ? 30 : 100);
    }

    private int bestTool(BlockState st) {
        int best = -1;
        float top = 1;
        for (int i = 9; i < 45; i++) {
            float s = bot.bag[i].isEmpty() ? 1 : bot.bag[i].getDestroySpeed(st) + (bot.bag[i].isCorrectToolForDrops(st) ? 0.5f : 0);
            if (s > top) {
                top = s;
                best = i;
            }
        }
        return best;
    }

    private void stopDigging() {
        if (digging != null && progress >= 0 && progress < 1) bot.dig(Action.ABORT_DESTROY_BLOCK, digging, Direction.DOWN);
        digging = null;
        progress = 0;
    }

    private boolean pickUp(int now, double within) {
        NetBot.Seen best = null;
        for (NetBot.Seen e : bot.seen.values()) {
            if (e.type != EntityType.ITEM || bad.contains((long) e.id) || e.dist(bot.body) > within) continue;
            if (best == null || e.dist(bot.body) < best.dist(bot.body)) best = e;
        }
        if (best == null) return false;
        if (best.id != wantItem) {
            wantItem = best.id;
            wantSince = now;
        }
        if (now - wantSince > 160 || (best.dist(bot.body) < 0.9 && now - wantSince > 60)) {
            bad.add((long) best.id); // yetib bo'lmaydi yoki sumka to'la
            return false;
        }
        if (best.dist(bot.body) < 0.5) return true; // endi tushgan narsa yarim soniyadan keyin olinadi
        walk(best.x, best.y, best.z, now);
        return true;
    }
}
