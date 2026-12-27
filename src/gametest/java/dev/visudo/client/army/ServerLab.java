package dev.visudo.client.army;

import com.google.gson.JsonParser;
import dev.visudo.army.Role;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Tajriba: botlar oddiy (tabiiy) dunyoda, ekransiz serverda, tezlashtirilgan vaqtda ishlaydi. {@code gradle runLab} bilan
 * ishga tushadi; sozlamalari: {@code -Dlab.order=gear|speedrun|survive|scout|blocks|senses|relics}, {@code lab.count}, {@code lab.ticks}, {@code lab.night}.
 */
public final class ServerLab implements DedicatedServerModInitializer {
    private final String order = System.getProperty("lab.order", "gear");
    private int max = Integer.getInteger("lab.ticks", 24000);
    private boolean told;
    private final int count = Integer.getInteger("lab.count", 1), every = Integer.getInteger("lab.every", 600);
    private Bot owner;
    private final BlockLab blocks = new BlockLab();
    private final SenseLab senses = new SenseLab();
    private final RelicLab relics = new RelicLab();
    private int t;
    private long wall;
    private final java.util.Map<String, String> last = new java.util.HashMap<>();
    private final java.util.Map<String, Float> health = new java.util.HashMap<>(), hurt = new java.util.TreeMap<>();

    @Override
    public void onInitializeServer() {
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    private static void run(MinecraftServer s, String line) {
        s.getCommands().performPrefixedCommand(s.createCommandSourceStack(), line);
    }

    private void tick(MinecraftServer s) {
        t++;
        ServerLevel lv = s.overworld();
        if (t == 20) {
            BlockPos sp = lv.getRespawnData().pos();
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) lv.getChunk((sp.getX() >> 4) + x, (sp.getZ() >> 4) + z); // balandlik faqat yuklangan joyda ma'lum
            int y = lv.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sp.getX(), sp.getZ());
            for (String l : System.getProperty("lab.setup", "").split(";")) if (!l.isBlank()) run(s, l);
            owner = Bot.join(s, lv, "LabOwner", Role.SOLDIER, sp.getX() + 0.5, y, sp.getZ() + 0.5, 0);
            owner.gameMode.changeGameModeForPlayer(net.minecraft.world.level.GameType.CREATIVE);
            String err = ArmyHub.start(s, owner.getUUID());
            if (err != null) throw new IllegalStateException(err);
        }
        if (order.equals("blocks") || order.equals("senses") || order.equals("relics")) {
            if (t == 60) s.tickRateManager().requestGameToSprint(max);
            if (t >= 60 && ((order.equals("blocks") ? blocks.tick(s, lv, t) : order.equals("relics") ? relics.tick(s, lv, t) : senses.tick(s, lv, t)) || t > max)) {
                System.out.println("LAB end t=" + t);
                t = Integer.MIN_VALUE;
                s.halt(false);
            }
            return;
        }
        if (t == 60) {
            for (int i = 0; i < count; i++) submit("{\"type\":\"spawn\",\"role\":\"worker\",\"count\":1,\"survive\":true}");
        }
        if (t == 80) {
            for (String l : System.getProperty("lab.after", "").split(";")) if (!l.isBlank()) run(s, l);
            if (!order.equals("survive")) submit("{\"type\":\"order\",\"kind\":\"" + order + "\",\"units\":\"all\",\"radius\":" + Integer.getInteger("lab.radius", 1500) + "}");
            s.tickRateManager().requestGameToSprint(max);
            wall = System.currentTimeMillis();
        }
        if (t < 80) return;
        if (t == 400) for (String l : System.getProperty("lab.later", "").split(";")) if (!l.isBlank()) run(s, l);
        for (Unit u : ArmyHub.unitsForTest()) {
            if (u.bot == null) continue;
            String now = u.label.replaceAll("\\d+", "#");
            boolean dead = u.bot.deathTime == 1;
            float hp = u.bot.getHealth(), was = health.getOrDefault(u.id, 20f);
            health.put(u.id, hp);
            if (hp < was && u.bot.isInWall() && u.bot.level() instanceof ServerLevel w) {
                BlockPos eye = BlockPos.containing(u.bot.getEyePosition());
                StringBuilder o = new StringBuilder("LAB wall t=" + t + " eye=" + u.bot.getEyePosition() + " hold=" + u.bot.getMainHandItem() + " dig=" + u.wander.digPos + " " + u.wander.progress + "/" + u.wander.need);
                for (int y = -2; y <= 1; y++) for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) o.append(' ').append(y).append(d.getName().charAt(0)).append('=').append(Survivor.path(w.getBlockState(eye.above(y).relative(d)).getBlock()));
                for (int y = -2; y <= 1; y++) o.append(" c").append(y).append('=').append(Survivor.path(w.getBlockState(eye.above(y)).getBlock()));
                System.out.println(o);
            }
            if (hp < was && u.bot.getLastDamageSource() != null) {
                net.minecraft.world.entity.Entity who = u.bot.getLastDamageSource().getEntity();
                String by = u.bot.getLastDamageSource().getMsgId() + (who == null ? "" : ":" + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(who.getType()).getPath());
                hurt.merge(by, was - hp, Float::sum);
                if ((by.equals("fall") || by.equals("stalagmite")) && was - hp > 2) {
                    System.out.println("LAB trail " + by + " " + (was - hp) + " t=" + t + " stands on " + Survivor.path(u.bot.getBlockStateOn().getBlock()));
                    trail.getOrDefault(u.id, new java.util.ArrayDeque<>()).forEach(System.out::println);
                }
                if (by.equals("fall")) System.out.println(String.format(java.util.Locale.ROOT, "LAB fall %.1f t=%d %s | %s", was - hp, t, u.bot.blockPosition().toShortString(), u.label));
            }
            java.util.ArrayDeque<String> tr = trail.computeIfAbsent(u.id, k -> new java.util.ArrayDeque<>());
            if (tr.size() > 40) tr.removeFirst();
            net.minecraft.world.phys.Vec3 mv = u.bot.getDeltaMovement();
            tr.add(String.format(java.util.Locale.ROOT, "LAB   %d %.2f %.2f %.2f v %.2f %.2f %.2f ground %b on %s sneak %b dig %s | %s | %s", t, u.bot.getX(), u.bot.getY(), u.bot.getZ(), mv.x, mv.y, mv.z, u.bot.onGround(),
                Survivor.path(u.bot.getBlockStateOn().getBlock()), u.bot.isShiftKeyDown(), u.wander.digPos == null ? "-" : u.wander.digPos.toShortString(), u.label, u.delver.debug()));
            boolean drop = u.bot.fallDistance > 5;
            if (drop && falling.add(u.id)) {
                System.out.println("LAB drop t=" + t + " " + u.bot.blockPosition().toShortString());
                tr.forEach(System.out::println);
            } else if (!drop) falling.remove(u.id);
            if (!now.equals(last.put(u.id, now)) || t % every == 0 || dead) print(s, u, dead);
            if (t % every == 0) around(u);
            if (t % every == 0 && Boolean.getBoolean("lab.where")) where(u);
        }
        if (order.equals("scout") && (t % 1200 == 0 || Atlas.get().full != null)) {
            Atlas a = Atlas.get();
            StringBuilder o = new StringBuilder("LAB atlas t=" + t + " " + a.status + " " + a.percent() + "% biomes " + a.biomes.size() + " open " + a.suspects.stream().filter(q -> !q.closed).count() + "/" + a.suspects.size() + " |");
            for (Atlas.Relic q : a.relics) o.append(' ').append(q.clue().kind()).append(' ').append(q.x()).append(',').append(q.z()).append(dev.visudo.core.SeedCracker.fits(lv.getSeed(), q.clue()) ? "" : " WRONG");
            System.out.println(o);
        }
        if (order.equals("scout") && Atlas.get().full != null && !told) {
            told = true;
            Atlas a = Atlas.get();
            System.out.println("LAB seed real " + lv.getSeed() + " found " + a.full + " t=" + t + " " + a.nearest("strongholds", owner.getX(), owner.getZ()));
            String then = System.getProperty("lab.then", "");
            if (then.isEmpty()) max = t + 5;
            else submit("{\"type\":\"order\",\"kind\":\"" + then + "\",\"units\":\"" + ArmyHub.unitsForTest().iterator().next().id + "\"}");
        }
        if (t >= max || ArmyHub.unitsForTest().stream().allMatch(u -> u.order == dev.visudo.army.OrderKind.IDLE) && t > 200) {
            for (Unit u : ArmyHub.unitsForTest()) if (u.bot != null) print(s, u, false);
            System.out.println("LAB end t=" + t + " real " + (System.currentTimeMillis() - wall) / 1000 + "s hurt " + hurt);
            t = Integer.MIN_VALUE;
            s.halt(false);
        }
    }

    private void print(MinecraftServer s, Unit u, boolean dead) {
        Bot b = u.bot;
        StringBuilder bag = new StringBuilder();
        for (int i = 0; i < 36; i++) {
            ItemStack st = b.getInventory().getItem(i);
            if (!st.isEmpty()) bag.append(Survivor.path(st.getItem())).append('*').append(st.getCount()).append(' ');
        }
        for (EquipmentSlot e : EquipmentSlot.values()) if (e != EquipmentSlot.MAINHAND && !b.getItemBySlot(e).isEmpty()) bag.append('[').append(Survivor.path(b.getItemBySlot(e).getItem())).append("] ");
        System.out.println(String.format(java.util.Locale.ROOT, "LAB t=%d %s%s %s %.0f %.0f %.0f hp=%.0f food=%d ms=%.1f | %s | %s", t, dead ? "DEAD " : "", u.name,
            b.level().dimension().identifier().getPath(), b.getX(), b.getY(), b.getZ(), b.getHealth(), b.getFoodData().getFoodLevel(),
            s.getAverageTickTimeNanos() / 1e6, u.label, bag) + " || " + u.delver.debug() + " " + u.run.splits + dragon(s, b));
    }

    private static String dragon(MinecraftServer s, Bot b) {
        if (b.level().dimension() != net.minecraft.world.level.Level.END) return "";
        var d = ((ServerLevel) b.level()).getDragons();
        return d.isEmpty() ? " no dragon" : String.format(java.util.Locale.ROOT, " dragon hp=%.0f me=%.1f head=%.1f at %s %s", d.get(0).getHealth(), Math.hypot(b.getX() - d.get(0).getX(), b.getZ() - d.get(0).getZ()), Math.hypot(b.getX() - d.get(0).head.getX(), b.getZ() - d.get(0).head.getZ()), d.get(0).blockPosition().toShortString(), d.get(0).getPhaseManager().getCurrentPhase().getPhase());
    }

    /** Tekshiruvchi uchun haqiqiy javob: yaqindagi strongholdning xonalari. Botning o'ziga hech qachon berilmaydi. */
    private static void where(Unit u) {
        if (!(u.bot.level() instanceof ServerLevel lv)) return;
        for (var st : lv.structureManager().startsForStructure(u.bot.chunkPosition(), x -> true)) {
            StringBuilder o = new StringBuilder("LAB where " + st.getStructure().type() + " " + st.getBoundingBox());
            for (var p : st.getPieces()) if (p.getClass().getSimpleName().matches("PortalRoom|StartPiece|MonsterThrone")) o.append(' ').append(p.getClass().getSimpleName()).append(p.getBoundingBox().getCenter().toShortString());
            System.out.println(o);
        }
    }

    /** Har botning oxirgi ikki soniyasi: yiqilganda nima bo'lganini ko'rsatadi. */
    private final java.util.Map<String, java.util.ArrayDeque<String>> trail = new java.util.HashMap<>();
    private final java.util.Set<String> falling = new java.util.HashSet<>();
    private final java.util.Map<String, BlockPos> stood = new java.util.HashMap<>();

    /** Bot uzoq vaqt bir joyda qolsa, atrofidagi bloklarni ko'rsatadi (tekshirish uchun). */
    private void around(Unit u) {
        Bot b = u.bot;
        BlockPos f = b.blockPosition(), was = stood.put(u.id, f);
        if (was == null || was.distManhattan(f) > 4) return;
        StringBuilder o = new StringBuilder("LAB around " + f.toShortString() + " ground=" + b.onGround() + " y=" + b.getY() + " own=" + b.own.size() + "\n");
        for (int y = 3; y >= -2; y--) {
            o.append("LABMAP y").append(f.getY() + y).append(": ");
            for (int z = -2; z <= 2; z++) {
                for (int x = -2; x <= 2; x++) {
                    String n = Survivor.path(b.level().getBlockState(f.offset(x, y, z)).getBlock());
                    o.append(n.equals("air") || n.equals("cave_air") ? "." : n.length() > 9 ? n.substring(0, 9) : n).append(' ');
                }
                o.append("| ");
            }
            o.append('\n');
        }
        System.out.print(o);
    }

    private static void submit(String json) {
        System.out.println("LAB " + ArmyHub.submit(JsonParser.parseString(json).getAsJsonObject()));
    }
}
