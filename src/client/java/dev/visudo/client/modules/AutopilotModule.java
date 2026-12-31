package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.client.VisudoClient;
import dev.visudo.core.ActionSetting;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.ListSetting;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import dev.visudo.core.Pathfinder;
import dev.visudo.core.Pathfinder.Node;
import dev.visudo.core.RoutePlan;
import dev.visudo.core.Trips;
import dev.visudo.core.Waypoints;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Walks to a place by itself: plans a route over the blocks (A*), then turns the player and holds the movement keys
 * the way a person would. Walking presses keys only: it does not place blocks. Only the mining mode ({@link AutoMine})
 * breaks blocks, to reach and dig the chosen kind. Start a trip with {@code /visudo goto x y z} (or from a waypoint);
 * stop it with {@code /visudo stop} or by switching the module off.
 */
public final class AutopilotModule extends Module {
    public static final int ANY_LEVEL = Integer.MIN_VALUE;
    private static final Trips TRIPS = new Trips();
    private static final long SEARCH_NANOS = 4_000_000L; // search time per tick
    private static String outcome = "idle", reason = "";
    private static int lastReplans;

    private final BoolSetting sprint = add(new BoolSetting("sprint", "Yo'lda yugurib boradi.", true));
    private final IntSetting turn = add(new IntSetting("turn", "Bir tikda eng ko'pi bilan necha gradus buriladi.", 25, 5, 90));
    private final IntSetting search = add(new IntSetting("search", "Yo'l qidirishda ko'rib chiqiladigan eng ko'p katak.", 8000, 1000, 30000));
    private final IntSetting timeout = add(new IntSetting("timeout", "Eng ko'pi bilan necha soniya yuradi (0 = cheklovsiz).", 180, 0, 900));
    private final IntSetting maxFall = add(new IntSetting("max-fall", "Eng ko'pi bilan necha blok pastga sakraydi.", 3, 1, 3));
    private final BoolSetting jump = add(new BoolSetting("jump", "Sakrab chiqishga ruxsat.", true));
    private final IntSetting minHealth = add(new IntSetting("min-health", "Jon shuncha qolsa to'xtaydi (0 = o'chiq).", 6, 0, 19));
    private final BoolSetting sound = add(new BoolSetting("sound", "Yetib borganda ovoz beradi.", true));

    private final ChoiceSetting target = add(new ChoiceSetting("manzil", "Yurish tugmasi qayerga olib boradi.", "qaragan joy",
        "qaragan joy", "saqlangan joy", "karavotim", "o'lgan joyim", "oldinga", "aylanib chiqish", "tasodifiy", "ortga"));
    private final ListSetting place = add(new ListSetting("saqlangan-joy", "Belgilangan joylar ro'yxati.", "hali yo'q",
        () -> Waypoints.shared().all().stream().map(Waypoints.Point::name).toList()));
    private final IntSetting far = add(new IntSetting("masofa", "Oldinga, aylanib chiqish va tasodifiy manzil uchun necha blok.", 200, 16, 5000));
    private final ListSetting being = add(new ListSetting("kimga-ergashish", "Yaqindagi mob, hayvon yoki o'yinchilar.", "yaqinda hech kim yo'q", AutopilotModule::beings));
    private final ListSetting ore = add(new ListSetting("qaziladigan-blok", "Atrofingizdagi bloklardan birini tanlang.", "diamond_ore", AutopilotModule::blocks));

    private final AutoMine mine = new AutoMine(this);
    private Entity followed;
    private int followAt;
    private ClientLevel level;
    private boolean hasGoal, paused, complete, announced, turned;
    private int goalX, goalY, goalZ;
    private List<Node> path;
    private Pathfinder.Search pending;
    private final Map<Node, Integer> deadEnds = new HashMap<>();
    private int idx, ticks, plannedAt, airTicks, noPath, stuck, plans, retryAt;
    private double lastX, lastZ, prevX, prevZ, walked, initial;

    public AutopilotModule() {
        super("autopilot", "Tanlangan joyga o'zi yo'l topib yuradi. Manzilni tanlang va Yurish tugmasini bosing.", Category.AUTOPILOT);
        showIf(() -> target.get().equals("saqlangan joy"), place);
        showIf(() -> List.of("oldinga", "aylanib chiqish", "tasodifiy", "ortga").contains(target.get()), far);
        add(new ActionSetting("yurish", "Tanlangan manzilga yo'l oladi.", () -> travel(false)));
        add(new ActionSetting("navbatga-qo'shish", "Hozirgi safardan keyin shu manzilga ham boradi.", () -> travel(true)));
        add(new ActionSetting("ergashish", "Tanlangan mob yoki o'yinchi ortidan yuradi.", this::follow));
        add(new ActionSetting("patrul", "Navbatdagi nuqtalarni aylanib yuradi (yana bossangiz to'xtaydi).", () -> {
            if (!active()) throw new IllegalStateException("Avval Yurish va Navbatga qo'shish bilan nuqtalar bering");
            if (!TRIPS.patrolling() && TRIPS.queued() == 0) throw new IllegalStateException("Patrul uchun navbatga yana nuqta qo'shing");
            Chat.info(TRIPS.togglePatrol() ? "Patrul yoqildi" : "Patrul o'chirildi");
        }));
        add(new ActionSetting("pauza-yoki-davom", "Safarni to'xtatib turadi yoki davom ettiradi.", () -> {
            if (!setPaused(!paused)) throw new IllegalStateException("Autopilot yurmayapti");
            Chat.info(paused ? "Pauza" : "Davom etaman");
        }));
        add(new ActionSetting("tanlangan-blokni-qazish", "Tanlangan blokni topib, yo'l ochib qazadi.", () -> startMining(ore.get())));
        add(new ActionSetting("qaragan-blokni-qazish", "Qarab turgan blokingiz turidagilarni qazadi.", () -> {
            if (!(Minecraft.getInstance().hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
                throw new IllegalStateException("Avval blokka qarang");
            }
            startMining(AutoMine.id(Minecraft.getInstance().level.getBlockState(hit.getBlockPos())));
        }));
        add(new ActionSetting("shu-joyni-saqlash", "Turgan joyingiz ro'yxatga qo'shiladi.", AutopilotModule::savePlace));
        add(new ActionSetting("joyni-o'chirish", "Tanlangan saqlangan joyni ro'yxatdan o'chiradi.", () -> {
            if (!Waypoints.shared().remove(place.get())) throw new IllegalStateException("Ro'yxat bo'sh");
            VisudoClient.saveWaypoints();
        }));
        group("Yo'l", target, place, far, setting("yurish"), setting("navbatga-qo'shish"), setting("pauza-yoki-davom"), setting("patrul"));
        group("Qazish", ore, setting("tanlangan-blokni-qazish"), setting("qaragan-blokni-qazish"));
        group("Ergashish", being, setting("ergashish"));
        group("Joylar", setting("shu-joyni-saqlash"), setting("joyni-o'chirish"));
        group("Yurish qoidalari", sprint, jump, maxFall, turn, minHealth, timeout, search, sound);
    }

    private static LocalPlayer me() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null) throw new IllegalStateException("Avval dunyoga kiring");
        return p;
    }

    /** Atrofdagi blok turlari (ro'yxat uchun). */
    private static List<String> blocks() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return List.of();
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        BlockPos at = mc.player.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-16, -12, -16), at.offset(16, 12, 16))) {
            BlockState s = mc.level.getBlockState(q);
            if (!s.isAir() && s.getFluidState().isEmpty()) out.add(AutoMine.id(s));
        }
        return List.copyOf(out);
    }

    private void startMining(String block) {
        me();
        if (!isEnabled() && !Modules.setEnabled(this, true)) throw new IllegalStateException("Autopilot yoqilmadi");
        TRIPS.clear();
        followed = null;
        hasGoal = false;
        paused = false;
        path = null;
        pending = null;
        outcome = "running";
        mine.start(block);
        Chat.info("Qazish: " + block);
    }

    void mineDone(String message) {
        finish("arrived", message);
    }

    /** Tanlangan manzilning nuqtalari (aylanib chiqish va tasodifiyda bir nechta). */
    private List<Trips.Goal> goals() {
        LocalPlayer p = me();
        ClientLevel lv = Minecraft.getInstance().level;
        int x = p.getBlockX(), z = p.getBlockZ();
        switch (target.get()) {
            case "saqlangan joy": {
                Waypoints.Point w = Waypoints.shared().get(place.get());
                if (w == null) throw new IllegalStateException("Avval joy saqlang (Shu joyni saqlash)");
                return List.of(point(w, lv));
            }
            case "o'lgan joyim": {
                Waypoints.Point w = Waypoints.shared().get("olim");
                if (w == null) throw new IllegalStateException("O'lgan joyingiz belgilanmagan (waypoints moduli yoqilgan bo'lsin)");
                return List.of(point(w, lv));
            }
            case "karavotim": {
                BlockPos at = p.blockPosition(), best = null;
                for (BlockPos q : BlockPos.betweenClosed(at.offset(-48, -16, -48), at.offset(48, 16, 48))) {
                    if (lv.getBlockState(q).is(BlockTags.BEDS) && (best == null || q.distSqr(at) < best.distSqr(at))) best = q.immutable();
                }
                if (best == null) throw new IllegalStateException("48 blok ichida karavot yo'q");
                return List.of(new Trips.Goal(best.getX(), best.getY() + 1, best.getZ()));
            }
            case "oldinga":
                return List.of(Trips.ahead(p.getX(), p.getZ(), p.getYRot(), far.get(), ANY_LEVEL));
            case "aylanib chiqish":
                return RoutePlan.spiral(x, z, Math.max(1, Math.min(5, far.get() / 64)), 32, ANY_LEVEL);
            case "tasodifiy":
                return RoutePlan.wander(x, z, Math.min(500, far.get()), 10, new java.util.Random(), ANY_LEVEL);
            case "ortga": {
                Trips.Goal g = TRIPS.origin();
                if (g == null) throw new IllegalStateException("Hali safar bo'lmagan");
                return List.of(g);
            }
            default: {
                BlockPos at = Aim.spot();
                return List.of(new Trips.Goal(at.getX(), at.getY(), at.getZ()));
            }
        }
    }

    /** Boshqa olamdagi joy Nether nisbatida hisoblanadi: portalga yaqin nuqta chiqadi. */
    private static Trips.Goal point(Waypoints.Point w, ClientLevel lv) {
        String here = lv.dimension() == Level.NETHER ? "nether" : lv.dimension() == Level.OVERWORLD ? "overworld" : "end";
        if (w.dim().equals(here)) return new Trips.Goal(w.x(), w.y(), w.z());
        if (w.dim().equals("end") || here.equals("end")) throw new IllegalStateException("Bu joy boshqa olamda: " + w.dim());
        Chat.info("Joy " + w.dim() + " olamida: unga mos portal nuqtasiga boraman");
        boolean toNether = here.equals("nether");
        return new Trips.Goal(Trips.convert(w.x(), toNether), ANY_LEVEL, Trips.convert(w.z(), toNether));
    }

    private void travel(boolean more) {
        List<Trips.Goal> all = goals();
        followed = null;
        boolean first = !more;
        for (Trips.Goal g : all) {
            if (!(first ? goTo(g.x(), g.y(), g.z()) : queue(g.x(), g.y(), g.z()))) throw new IllegalStateException("Autopilot yoqilmadi");
            first = false;
        }
        Chat.info(all.size() > 1 ? "Marshrut: " + all.size() + " nuqta" : (more ? "Navbatga qo'shildi: " : "Yo'lga chiqdim: ") + show(all.get(0)));
    }

    private static List<String> beings() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return List.of();
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        for (Entity e : mc.level.entitiesForRendering()) if (e != mc.player && e instanceof LivingEntity && e.distanceTo(mc.player) < 96) out.add(e.getName().getString());
        return List.copyOf(out);
    }

    private void follow() {
        LocalPlayer p = me();
        Entity best = null;
        for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) {
            if (e == p || !(e instanceof LivingEntity) || !e.isAlive() || !e.getName().getString().equals(being.get())) continue;
            if (best == null || e.distanceToSqr(p) < best.distanceToSqr(p)) best = e;
        }
        if (best == null) throw new IllegalStateException("Yaqinda hech kim yo'q");
        if (!goTo(best.getBlockX(), best.getBlockY(), best.getBlockZ())) throw new IllegalStateException("Autopilot yoqilmadi");
        followed = best;
        followAt = 0;
        Chat.info(being.get() + " ortidan yuraman");
    }

    /** Ergashilayotgan jonzot siljigan bo'lsa, manzilni yangilaydi. true - hozircha yonida turibmiz. */
    private boolean trail(LocalPlayer p) {
        if (followed == null) return false;
        if (followed.isRemoved() || !followed.isAlive()) {
            followed = null;
            return false;
        }
        boolean near = p.distanceToSqr(followed) < 9;
        if (!near && ++followAt % 15 == 0 && (Math.abs(followed.getBlockX() - goalX) > 1 || Math.abs(followed.getBlockZ() - goalZ) > 1)) {
            setGoal(followed.getBlockX(), followed.getBlockY(), followed.getBlockZ());
        }
        return near;
    }

    private static void savePlace() {
        LocalPlayer p = me();
        String dim = Minecraft.getInstance().level.dimension() == Level.NETHER ? "nether"
            : Minecraft.getInstance().level.dimension() == Level.OVERWORLD ? "overworld" : "end";
        for (int i = 1; ; i++) {
            if (Waypoints.shared().get("joy-" + i) != null) continue;
            if (!Waypoints.shared().add("joy-" + i, p.getBlockX(), feet(p), p.getBlockZ(), dim)) throw new IllegalStateException("Ro'yxat to'lgan");
            VisudoClient.saveWaypoints();
            Chat.info("Saqlandi: joy-" + i);
            return;
        }
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    /** "running", "arrived", "failed", "stopped" or "idle": how the last trip ended. */
    public static String lastOutcome() {
        return outcome;
    }

    /** How many times the last leg was planned again after its first plan. */
    public static int lastReplans() {
        return lastReplans;
    }

    public static Trips trips() {
        return TRIPS;
    }

    public static boolean active() {
        return Modules.get("autopilot") instanceof AutopilotModule m && m.isEnabled() && m.hasGoal;
    }

    /** Starts (or redirects) a trip. {@code y} may be {@link #ANY_LEVEL}. False when there is no world or the module failed. */
    public static boolean goTo(int x, int y, int z) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        if (!(Modules.get("autopilot") instanceof AutopilotModule m)) return false;
        if (!m.isEnabled() && !Modules.setEnabled(m, true)) return false;
        TRIPS.clear();
        TRIPS.started(new Trips.Goal(x, y, z), new Trips.Goal(mc.player.getBlockX(), feet(mc.player), mc.player.getBlockZ()));
        m.mine.stop();
        release(mc);
        m.paused = false;
        m.setGoal(x, y, z);
        m.warnings(mc);
        return true;
    }

    /** Adds a point after the current one, or starts a trip there when none is running. */
    public static boolean queue(int x, int y, int z) {
        if (!active()) return goTo(x, y, z);
        TRIPS.add(new Trips.Goal(x, y, z));
        return true;
    }

    public static void stop() {
        if (Modules.get("autopilot") instanceof AutopilotModule m && m.isEnabled()) Modules.setEnabled(m, false);
    }

    /** Pauses or resumes the running trip. False when nothing is running. */
    public static boolean setPaused(boolean value) {
        if (!active() || !(Modules.get("autopilot") instanceof AutopilotModule m)) return false;
        m.paused = value;
        m.path = null;
        m.pending = null;
        release(Minecraft.getInstance());
        return true;
    }

    public static String show(Trips.Goal g) {
        return g.x() + " " + (g.y() == ANY_LEVEL ? "~" : String.valueOf(g.y())) + " " + g.z();
    }

    public static List<String> status() {
        List<String> out = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.player == null || !(Modules.get("autopilot") instanceof AutopilotModule m)) {
            out.add("autopilot yurmayapti. Oxirgi holat: " + (reason.isEmpty() ? "yo'q" : reason));
            return out;
        }
        double left = m.left(mc.player);
        out.add("nishon: " + show(new Trips.Goal(m.goalX, m.goalY, m.goalZ)) + (m.paused ? " (pauza)" : ""));
        out.add("qoldi " + Math.round(left) + " blok, " + Trips.percent(m.initial, left) + "%, taxminan " + Trips.etaSeconds(left, m.walked, m.ticks) + " s");
        out.add("yurildi " + Math.round(m.walked) + " blok, " + m.ticks / 20 + " s; navbatda " + TRIPS.queued() + (TRIPS.patrolling() ? ", patrul" : ""));
        return out;
    }

    private double left(LocalPlayer p) {
        return Math.hypot(goalX + 0.5 - p.getX(), goalZ + 0.5 - p.getZ());
    }

    private void warnings(Minecraft mc) {
        if (mc.player.getFoodData().getFoodLevel() <= 6) Chat.info("Diqqat: ochlik past, yugura olmaysiz.");
        long time = mc.level.getDayTime() % 24000;
        if (mc.level.dimension() == Level.OVERWORLD && time >= 13000 && time < 23000) Chat.info("Diqqat: hozir tun.");
    }

    void setGoal(int x, int y, int z) {
        LocalPlayer p = Minecraft.getInstance().player;
        goalX = x;
        goalY = y;
        goalZ = z;
        hasGoal = true;
        path = null;
        pending = null;
        deadEnds.clear();
        idx = 0;
        ticks = plannedAt = airTicks = noPath = stuck = plans = retryAt = lastReplans = 0;
        announced = turned = false;
        walked = 0;
        outcome = "running";
        if (p != null) {
            lastX = prevX = p.getX();
            lastZ = prevZ = p.getZ();
            initial = left(p);
        }
    }

    @Override
    protected void onEnable() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) throw new IllegalStateException("not in a world");
        level = mc.level;
        mine.stop();
        hasGoal = false;
        paused = false;
        path = null;
        pending = null;
    }

    @Override
    protected void onDisable() {
        Minecraft mc = Minecraft.getInstance();
        if (outcome.equals("running")) {
            outcome = "stopped";
            reason = "o'zingiz to'xtatdingiz";
        }
        TRIPS.clear();
        mine.stop();
        followed = null;
        hasGoal = false;
        paused = false;
        path = null;
        pending = null;
        level = null;
        if (mc.getWindow() != null) KeyMapping.setAll(); // keys go back to what the hands are really doing
    }

    private void finish(String result, String message) {
        outcome = result;
        reason = message;
        Chat.info(message);
        Modules.setEnabled(this, false);
    }

    private void fail(LocalPlayer p, String message) {
        finish("failed", message + " Nishongacha " + Math.round(left(p)) + " blok qoldi.");
    }

    /** Yo'l topilmadi: qazish rejimida boshqa blokka o'tadi, safarda to'xtaydi. */
    private void giveUp(LocalPlayer p, String message) {
        if (!mine.running()) {
            fail(p, message);
            return;
        }
        mine.skip();
        path = null;
        pending = null;
        release(Minecraft.getInstance());
    }

    static void release(Minecraft mc) {
        var o = mc.options;
        o.keyUp.setDown(false);
        o.keySprint.setDown(false);
        o.keyJump.setDown(false);
        o.keyAttack.setDown(false);
    }

    /** The cell the feet are in. On a slab or dirt path the player stands a little below the next block. */
    private static int feet(LocalPlayer p) {
        return Mth.floor(p.getY() + 0.5);
    }

    private Pathfinder.Options options() {
        // qazishda suzish va jar ustidan sakrash yo'q
        return mine.running() ? new Pathfinder.Options(maxFall.get(), jump.get(), false, false) : new Pathfinder.Options(maxFall.get(), jump.get());
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level != level) {
            finish("failed", "Dunyodan chiqildi, to'xtadim.");
            return;
        }
        if (!hasGoal && !mine.running()) {
            try {
                travel(false); // modul tugmasi yoki klavish bilan yoqildi: tanlangan manzilga
            } catch (IllegalStateException e) {
                finish("failed", e.getMessage());
            }
            return;
        }
        if (!p.isAlive()) {
            finish("failed", "O'yinchi halok bo'ldi, to'xtadim.");
            return;
        }
        double moved = Math.hypot(p.getX() - prevX, p.getZ() - prevZ);
        prevX = p.getX();
        prevZ = p.getZ();
        if (mc.screen != null || paused) { // a menu or chat is open, or the trip is paused: stand still
            release(mc);
            return;
        }
        if (moved < 2) walked += moved; // a teleport is not walking
        ticks++;
        if (trail(p)) {
            release(mc);
            return;
        }
        if (!mine.running() && timeout.get() > 0 && followed == null && ticks > timeout.get() * 20) {
            fail(p, "Vaqt tugadi, to'xtadim.");
            return;
        }
        if (minHealth.get() > 0 && p.getHealth() <= minHealth.get()) {
            fail(p, "Jon kam qoldi, to'xtadim.");
            return;
        }
        if (mine.running()) {
            if (!mine.tick(mc, p)) return;
        } else if (left(p) < 1.0 && (goalY == ANY_LEVEL || Math.abs(p.getY() - goalY) < 0.75)) {
            if (followed == null) arrive(mc, p);
            else release(mc);
            return;
        }
        if (path != null && (offPath(p) || (ticks % 10 == 0 && p.onGround() && blocked(mc)))) {
            path = null;
            pending = null;
        }
        boolean stale = path != null && !complete && ticks - plannedAt >= 40 && (p.onGround() || p.isInWater()); // never mid-jump
        if (pending == null && (path == null || stale)) startSearch(mc, p);
        if (pending != null && !advance(p)) return;
        if (path == null) {
            release(mc);
            return;
        }
        follow(mc, p);
        if (!mine.dug()) watchProgress(p);
    }

    private void arrive(Minecraft mc, LocalPlayer p) {
        if (sound.get()) p.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        Trips.Goal next = TRIPS.arrived(new Trips.Goal(goalX, goalY, goalZ));
        if (next == null) {
            finish("arrived", "Yetib keldim (" + Math.round(walked) + " blok, " + ticks / 20 + " s).");
            return;
        }
        Chat.info("Nuqtaga yetdim, keyingisi: " + show(next));
        release(mc);
        setGoal(next.x(), next.y(), next.z());
    }

    /** True when the player is nowhere near the route any more (pushed, fell, teleported, washed away). */
    private boolean offPath(LocalPlayer p) {
        if (!p.onGround() && !p.isInWater()) return false;
        int from = Math.max(0, idx - 2), to = Math.min(path.size() - 1, idx + 4);
        double best = Double.MAX_VALUE;
        for (int i = from; i <= to; i++) best = Math.min(best, flat(p, path.get(i)));
        return best > 3.5 || (p.onGround() && Math.abs(p.getY() - path.get(Math.min(idx, path.size() - 1)).y()) > 5);
    }

    /** True when something changed on the next few steps, such as a block placed in the way. */
    private boolean blocked(Minecraft mc) {
        WorldTerrain terrain = new WorldTerrain(mc.level, mine.running());
        Pathfinder.Options opt = options();
        for (int i = Math.max(1, idx + 1); i < Math.min(path.size(), idx + 5); i++) {
            if (!Pathfinder.legalMove(terrain, path.get(i - 1), path.get(i), opt)) return true;
        }
        return false;
    }

    private void startSearch(Minecraft mc, LocalPlayer p) {
        if (ticks < retryAt) return;
        if (!p.onGround() && !p.isInWater() && airTicks++ < 40) return; // let a fall finish first
        airTicks = 0;
        Node start = new Node(p.getBlockX(), feet(p), p.getBlockZ());
        WorldTerrain terrain = new WorldTerrain(mc.level, mine.running());
        pending = mine.running()
            ? new Pathfinder.Search(terrain, start, goalX, goalY, goalZ, search.get(), options(), 1.5, 2)
            : new Pathfinder.Search(terrain, start, goalX, goalY, goalZ, search.get(), options());
    }

    /** Works on the search for a few milliseconds. False when the trip ended. */
    private boolean advance(LocalPlayer p) {
        long t0 = System.nanoTime();
        boolean done;
        do {
            done = pending.step(100);
        } while (!done && System.nanoTime() - t0 < SEARCH_NANOS);
        if (!done) return true;
        Pathfinder.Result r = pending.result();
        pending = null;
        plannedAt = ticks;
        lastReplans = plans++;
        if (r.path().size() <= 1 && !r.complete()) {
            path = null;
            retryAt = ticks + 20; // give chunks a second to load
            if (++noPath >= 3) {
                giveUp(p, "Yo'l topilmadi (to'siq bor yoki joy hali yuklanmagan).");
                return false;
            }
            return true;
        }
        noPath = 0;
        path = r.path();
        complete = r.complete();
        idx = nearest(p);
        if (!announced) {
            announced = true;
            Chat.info(complete ? "Yo'l topildi: " + (path.size() - 1) + " qadam." : "Yo'l to'liq topilmadi, eng yaqin joygacha boraman.");
        }
        return true;
    }

    /** The player may have walked on while the search ran: start from the closest of the first steps. */
    private int nearest(LocalPlayer p) {
        int found = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < Math.min(path.size(), 12); i++) {
            double d = flat(p, path.get(i));
            if (Math.abs(path.get(i).y() - feet(p)) <= 1 && d < best) {
                best = d;
                found = i;
            }
        }
        return found;
    }

    private static double flat(LocalPlayer p, Node n) {
        return Math.hypot(n.x() + 0.5 - p.getX(), n.z() + 0.5 - p.getZ());
    }

    private static double surface(ClientLevel level, Node n) {
        BlockPos pos = new BlockPos(n.x(), n.y() - 1, n.z());
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? n.y() : n.y() - 1 + shape.max(Direction.Axis.Y);
    }

    private void follow(Minecraft mc, LocalPlayer p) {
        while (idx < path.size() - 1) {
            Node n = path.get(idx), next = path.get(idx + 1);
            boolean rose = idx > 0 && n.y() > path.get(idx - 1).y();
            boolean reached = flat(p, n) < 0.6 && (!rose || p.getY() >= surface(mc.level, n) - 0.2);
            boolean passed = next.y() == n.y() && feet(p) == n.y() && flat(p, next) < 0.7;
            if (reached || passed) idx++;
            else break;
        }
        Node t = path.get(idx);
        if (mine.running() && mine.clear(mc, p, t)) return;
        double dx = t.x() + 0.5 - p.getX(), dz = t.z() + 0.5 - p.getZ();
        double flat = Math.hypot(dx, dz);
        if (idx == path.size() - 1 && flat < 0.6 && !complete) { // the closest point was reached: look further
            if (deadEnds.merge(t, 1, Integer::sum) >= 3) {
                giveUp(p, "Aylanib qoldim, nishonga yo'l yo'q.");
                return;
            }
            path = null;
            release(mc);
            return;
        }
        float left = 0;
        if (flat > 0.05) {
            float want = (float) Math.toDegrees(Math.atan2(-dx, dz)); // yaw 0 looks along +z
            float cur = p.getYRot();
            float diff = Mth.wrapDegrees(want - cur);
            float step = Mth.clamp(diff, -turn.get(), turn.get());
            p.setYRot(cur + step);
            left = Math.abs(diff - step);
        }
        var o = mc.options;
        boolean forward = left < 40;
        if (!forward) turned = true;
        o.keyUp.setDown(forward);
        o.keyDown.setDown(false);
        o.keyLeft.setDown(false);
        o.keyRight.setDown(false);
        o.keySprint.setDown(sprint.get() && forward && left < 12 && p.onGround());
        o.keyJump.setDown(jump.get() && forward && p.onGround() && t.y() > feet(p) && flat < 1.3);
    }

    /** Every 1.5 seconds: if hardly any distance was covered, plan again; after three failures give up. */
    private void watchProgress(LocalPlayer p) {
        if (ticks % 30 != 0 || path == null) return;
        double moved = Math.hypot(p.getX() - lastX, p.getZ() - lastZ);
        lastX = p.getX();
        lastZ = p.getZ();
        boolean wasTurning = turned;
        turned = false;
        if (moved >= 1.0) {
            stuck = 0;
        } else if (moved < 0.3 && !wasTurning && path.size() > 1) {
            path = null;
            pending = null;
            if (++stuck >= 3) giveUp(p, "Tiqilib qoldim, to'xtadim.");
        }
    }

    /** The loaded world as the pathfinder sees it. One instance per search; looks are cached. */
    private static final class WorldTerrain implements Pathfinder.Terrain {
        private static final int SOLID = 1, AVOID = 2, FLOOR = 4, HARM = 8, DIG = 16;
        private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        private final ClientLevel level;
        private final int minY;
        private final boolean digging;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        private final Map<Long, Integer> cache = new HashMap<>();

        WorldTerrain(ClientLevel level, boolean digging) {
            this.level = level;
            this.minY = level.getMinY();
            this.digging = digging;
        }

        private static boolean harmful(BlockState s) {
            if (s.is(Blocks.CAMPFIRE) || s.is(Blocks.SOUL_CAMPFIRE)) return s.getValue(CampfireBlock.LIT);
            return s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK)
                || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.COBWEB) || s.is(Blocks.POWDER_SNOW)
                || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POINTED_DRIPSTONE)
                || s.is(Blocks.NETHER_PORTAL) || s.is(Blocks.END_PORTAL) || s.is(Blocks.END_GATEWAY);
        }

        private int look(int x, int y, int z) {
            long k = BlockPos.asLong(x, y, z);
            Integer have = cache.get(k);
            if (have != null) return have;
            int v;
            pos.set(x, y, z);
            if (y < minY) {
                v = SOLID; // below the world: a wall, never a floor
            } else if (!level.hasChunkAt(pos)) {
                v = SOLID; // not loaded yet: unknown counts as a wall
            } else {
                BlockState s = level.getBlockState(pos);
                VoxelShape shape = s.getCollisionShape(level, pos);
                double top = shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
                boolean harm = s.getFluidState().is(FluidTags.LAVA) || harmful(s);
                boolean solid = !shape.isEmpty() && (top > 0.25 || harm); // carpet and thin snow are walked over
                boolean avoid = !s.getFluidState().isEmpty() || harmful(s);
                boolean floor = solid && !avoid && top <= 1 && (s.isCollisionShapeFullBlock(level, pos)
                    || (top >= 0.5 && shape.min(Direction.Axis.X) <= 0 && shape.max(Direction.Axis.X) >= 1
                        && shape.min(Direction.Axis.Z) <= 0 && shape.max(Direction.Axis.Z) >= 1));
                v = (solid ? SOLID : 0) | (avoid ? AVOID : 0) | (harm ? HARM : 0)
                    | (floor ? FLOOR | ((int) Math.round(top * 16) << 8) : 0);
                if (digging && solid && !avoid && AutoMine.diggable(level, pos.immutable())) v |= DIG;
            }
            cache.put(k, v);
            return v;
        }

        @Override
        public boolean solid(int x, int y, int z) {
            return (look(x, y, z) & (SOLID | DIG)) == SOLID;
        }

        @Override
        public boolean diggable(int x, int y, int z) {
            return (look(x, y, z) & DIG) != 0;
        }

        /** Qazib o'tish yurishdan qimmat. */
        @Override
        public double extra(int x, int y, int z) {
            return diggable(x, y, z) ? 3 : 0;
        }

        @Override
        public boolean avoid(int x, int y, int z) {
            return (look(x, y, z) & AVOID) != 0;
        }

        @Override
        public boolean floor(int x, int y, int z) {
            return (look(x, y, z) & FLOOR) != 0;
        }

        @Override
        public double top(int x, int y, int z) {
            int v = look(x, y, z);
            return (v & FLOOR) != 0 ? (v >> 8) / 16.0 : 1;
        }

        /** Staying away from lava, cactus and the like, and from the edges of high drops. */
        @Override
        public double penalty(int x, int y, int z) {
            double cost = 0;
            for (int[] d : SIDES) {
                int nx = x + d[0], nz = z + d[1];
                if (((look(nx, y, nz) | look(nx, y - 1, nz)) & HARM) != 0) cost += 3;
                else if (open(nx, y, nz) && open(nx, y - 1, nz) && open(nx, y - 2, nz) && open(nx, y - 3, nz) && open(nx, y - 4, nz)) cost += 0.5;
            }
            return cost;
        }

        private boolean open(int x, int y, int z) {
            return (look(x, y, z) & SOLID) == 0;
        }
    }
}
