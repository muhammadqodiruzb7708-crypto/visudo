package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.BoolSetting;
import dev.visudo.core.Category;
import dev.visudo.core.DoubleSetting;
import dev.visudo.core.IntSetting;
import dev.visudo.core.NbsSong;
import dev.visudo.core.NotePlan;
import dev.visudo.core.Module;
import dev.visudo.core.Modules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Plays a song (.nbs file from the visudo/songs folder) on the note blocks around you. First it tunes the blocks
 * (a right click turns a block one pitch up), then it plays the song by hitting the blocks at the right moments. Both
 * are ordinary clicks within reach. Note blocks need air above them. Start with {@code /visudo notebot play <song>}.
 * Works in survival only (in creative a hit breaks the block).
 */
public final class NotebotModule extends Module {
    private enum Phase { IDLE, TUNING, PLAYING }

    private final IntSetting clicksPerTick = add(new IntSetting("clicks-per-tick", "Sozlashda bir tikda eng ko'pi bilan nechta bosish.", 2, 1, 8));
    private final DoubleSetting speed = add(new DoubleSetting("speed", "Ijro tezligi (1 = fayldagidek).", 1.0, 0.5, 2.0));
    private final BoolSetting loop = add(new BoolSetting("loop", "Qo'shiq tugagach boshidan qaytadan boshlaydi.", false));

    private Phase phase = Phase.IDLE;
    private NbsSong pending;
    private NbsSong song;
    private final List<BlockPos> blocks = new ArrayList<>();
    private final Set<Integer> dead = new HashSet<>();
    private NotePlan.Assignment plan;
    private TreeMap<Integer, List<Integer>> schedule;
    private int[] lastClick;
    private int tick, playTick, lastScheduled, played, clicks;
    private boolean finished;

    public NotebotModule() {
        super("notebot", "Nota bloklarni sozlab, .nbs qo'shiqni ijro etadi. Fayllar visudo/songs papkasida.", Category.MISC);
        dev.visudo.core.ListSetting song = add(new dev.visudo.core.ListSetting("qo'shiq", "visudo/songs papkasidagi .nbs fayllar.", "papka bo'sh", NotebotModule::songs));
        add(new dev.visudo.core.ActionSetting("ijro-etish", "Tanlangan qo'shiqni boshlaydi.", () -> {
            if (!play(song.get())) throw new IllegalStateException("Boshlanmadi: qo'shiq va yonidagi nota bloklarni tekshiring");
        }));
        add(new dev.visudo.core.ActionSetting("to'xtatish", "Ijroni to'xtatadi.", NotebotModule::stop));
    }

    @Override
    public boolean persistEnabled() {
        return false;
    }

    public static Path songsDir() {
        return FabricLoader.getInstance().getGameDir().resolve("visudo").resolve("songs");
    }

    /** The names (without .nbs) of the songs in the songs folder. */
    public static List<String> songs() {
        List<String> out = new ArrayList<>();
        try (Stream<Path> s = Files.isDirectory(songsDir()) ? Files.list(songsDir()) : Stream.<Path>empty()) {
            s.map(f -> f.getFileName().toString()).filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".nbs"))
                .forEach(n -> out.add(n.substring(0, n.length() - 4)));
        } catch (IOException e) {
            // an unreadable folder is the same as an empty one
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    /** Loads a song from the songs folder and starts it. False (with a chat line) when it could not start. */
    public static boolean play(String name) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return false;
        if (!(Modules.get("notebot") instanceof NotebotModule m)) return false;
        String wanted = name.trim();
        if (wanted.toLowerCase(Locale.ROOT).endsWith(".nbs")) wanted = wanted.substring(0, wanted.length() - 4);
        String file = null;
        for (String s : songs()) if (s.equalsIgnoreCase(wanted)) file = s;
        if (file == null) {
            Chat.info("Bunday qo'shiq yo'q. Fayllar: " + songsDir());
            return false;
        }
        NbsSong parsed;
        try {
            parsed = NbsSong.parse(Files.readAllBytes(songsDir().resolve(file + ".nbs")));
        } catch (IOException | IllegalArgumentException e) {
            Chat.info("Qo'shiqni o'qib bo'lmadi: " + e.getMessage());
            return false;
        }
        m.pending = parsed;
        if (!m.isEnabled()) return Modules.setEnabled(m, true);
        return true;
    }

    public static void stop() {
        if (Modules.get("notebot") instanceof NotebotModule m && m.isEnabled()) Modules.setEnabled(m, false);
    }

    /** "idle", "tuning" or "playing". */
    public String phaseName() {
        return phase.name().toLowerCase(Locale.ROOT);
    }

    /** Hits sent to note blocks since the module was switched on. */
    public int played() {
        return played;
    }

    /** Right clicks sent while tuning. */
    public int clicks() {
        return clicks;
    }

    /** True when the last song played to its end. */
    public boolean finished() {
        return finished;
    }

    @Override
    protected void onEnable() {
        phase = Phase.IDLE;
        played = clicks = tick = playTick = 0;
        finished = false;
        dead.clear();
        blocks.clear();
    }

    @Override
    protected void onDisable() {
        phase = Phase.IDLE;
        pending = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
    }

    private static String instrumentOf(BlockState st) {
        return st.getValue(BlockStateProperties.NOTEBLOCK_INSTRUMENT).getSerializedName();
    }

    private void begin(Minecraft mc, LocalPlayer p, ClientLevel level, NbsSong s) {
        if (p.getAbilities().instabuild) {
            Chat.info("Kreativ rejimda nota blokni urish uni sindiradi. Survival rejimiga o'ting.");
            Modules.setEnabled(this, false);
            return;
        }
        song = s;
        blocks.clear();
        dead.clear();
        double r = Breaking.reach(p), r2 = r * r;
        int n = (int) Math.ceil(r);
        List<BlockPos> found = new ArrayList<>();
        BlockPos base = p.blockPosition();
        for (int dx = -n; dx <= n; dx++) {
            for (int dy = -n; dy <= n + 1; dy++) {
                for (int dz = -n; dz <= n; dz++) {
                    BlockPos pos = base.offset(dx, dy, dz);
                    BlockState st = level.getBlockState(pos);
                    if (!st.is(Blocks.NOTE_BLOCK) || !level.getBlockState(pos.above()).isAir()) continue;
                    if (Breaking.distSq(p, pos) > r2) continue;
                    String inst = instrumentOf(st);
                    boolean tunable = false;
                    for (String known : NotePlan.INSTRUMENTS) if (known.equals(inst)) tunable = true;
                    if (tunable) found.add(pos);
                }
            }
        }
        found.sort((a, b) -> Double.compare(Breaking.distSq(p, a), Breaking.distSq(p, b)));
        List<NotePlan.Slot> slots = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            blocks.add(found.get(i));
            slots.add(new NotePlan.Slot(i, instrumentOf(level.getBlockState(found.get(i)))));
        }
        List<NotePlan.Need> needs = NotePlan.needs(s);
        plan = NotePlan.assign(needs, slots);
        int skipped = NotePlan.skipped(s, plan);
        if (plan.tuning().isEmpty()) {
            Chat.info("Yaqinda mos nota blok yo'q (ustida bo'sh joy bo'lishi kerak, qo'l yetadigan masofada).");
            Modules.setEnabled(this, false);
            return;
        }
        schedule = NotePlan.schedule(s, plan, speed.get());
        lastScheduled = schedule.isEmpty() ? 0 : schedule.lastKey();
        lastClick = new int[blocks.size()];
        java.util.Arrays.fill(lastClick, -100);
        tick = 0;
        Chat.info("\"" + (s.name.isEmpty() ? "qo'shiq" : s.name) + "\": " + blocks.size() + " ta nota blok topildi, " + needs.size()
            + " xil nota kerak" + (plan.approximate().isEmpty() ? "" : ", " + plan.approximate().size() + " tasi taxminiy")
            + (skipped > 0 ? ", " + skipped + " nota o'tkazib yuboriladi (asbob yo'q)" : "") + ". Sozlanyapti...");
        phase = Phase.TUNING;
    }

    private boolean click(Minecraft mc, LocalPlayer p, BlockPos pos) {
        if (p.isShiftKeyDown()) return false;
        Vec3 at = new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
        InteractionResult r = mc.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, pos, false));
        if (r instanceof InteractionResult.Success) {
            p.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private void end(boolean completed, String text) {
        finished = completed;
        phase = Phase.IDLE;
        Chat.info(text);
        Modules.setEnabled(this, false);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        ClientLevel level = mc.level;
        if (p == null || level == null || mc.gameMode == null) return;
        if (pending != null) {
            NbsSong s = pending;
            pending = null;
            begin(mc, p, level, s);
            return;
        }
        if (phase == Phase.IDLE || mc.screen != null) return;
        double r = Breaking.reach(p), r2 = r * r;
        tick++;
        if (phase == Phase.TUNING) {
            int budget = clicksPerTick.get();
            boolean allDone = true;
            for (Map.Entry<Integer, Integer> e : plan.tuning().entrySet()) {
                int id = e.getKey();
                if (dead.contains(id)) continue;
                BlockPos pos = blocks.get(id);
                BlockState st = level.getBlockState(pos);
                if (!st.is(Blocks.NOTE_BLOCK)) {
                    dead.add(id);
                    continue;
                }
                if (st.getValue(BlockStateProperties.NOTE) == e.getValue()) continue;
                allDone = false;
                if (budget <= 0 || tick - lastClick[id] < 4 || Breaking.distSq(p, pos) > r2) continue;
                if (click(mc, p, pos)) {
                    lastClick[id] = tick;
                    budget--;
                    clicks++;
                }
            }
            if (allDone) {
                phase = Phase.PLAYING;
                playTick = 0;
                Chat.info("Sozlandi, ijro boshlandi.");
            } else if (tick > 2400) {
                end(false, "Sozlash tugamadi (blokka yetib bo'lmayapti yoki server rad etdi).");
            }
            return;
        }
        List<Integer> hits = schedule.get(playTick);
        if (hits != null) {
            boolean any = false;
            for (int id : hits) {
                if (dead.contains(id)) continue;
                BlockPos pos = blocks.get(id);
                BlockState st = level.getBlockState(pos);
                if (!st.is(Blocks.NOTE_BLOCK) || Breaking.distSq(p, pos) > r2) continue;
                if (st.getDestroyProgress(p, level, pos) >= 1.0f) {
                    end(false, "Qo'ldagi asbob nota blokni bir zarbada sindiradi. Qo'lni bo'shating.");
                    return;
                }
                if (mc.gameMode.startDestroyBlock(pos, Direction.UP)) {
                    played++;
                    any = true;
                }
            }
            if (any) {
                mc.gameMode.stopDestroyBlock();
                p.swing(InteractionHand.MAIN_HAND);
            }
        }
        playTick++;
        if (playTick > lastScheduled + 2) {
            if (loop.get()) playTick = 0;
            else end(true, "Qo'shiq tugadi (" + played + " nota).");
        }
    }
}
