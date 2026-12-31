package dev.visudo.client.net;

import dev.visudo.client.Chat;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/**
 * Egasi o'ynayotgan serverga offline akkauntlar bilan kiradigan botlar guruhi. Botlar faqat egasi turgan serverga kiradi,
 * birin-ketin, eng ko'pi bilan {@link #MAX} ta; aloqa uzilsa o'zi qaytadi, haydalgan yoki taqiqlangan bo'lsa qaytmaydi.
 */
public final class NetSquad {
    public static final int MAX = 10;
    private static final int JOIN_EVERY = 90;
    private static final int[] RETRY = {100, 300, 900, 2400, 6000};
    private static final List<Member> TEAM = new ArrayList<>();
    private static InetSocketAddress address;
    private static String host = "", prefix = "Visudo";
    private static int ticks, lastJoin;
    private static boolean guard = true;
    private static NetBrain.Order order = NetBrain.Order.FOLLOW;
    /** Yuborilgan joy (null - egasiga ergashadi) va u qaysi olamda. */
    private static Vec3 point;
    private static Object pointLevel;
    /** Dehqonchilik buyrug'i: {@code point} - dala markazi. */
    private static boolean farming;
    /** Patrulning ikkinchi uchi (null - patrul yo'q); birinchisi - {@code point}. */
    private static Vec3 patrolEnd;

    private static final java.util.Set<net.minecraft.core.BlockPos> claimed = new java.util.HashSet<>();

    private NetSquad() {
    }

    private static final class Member {
        final String name;
        final int number;
        NetBot bot;
        NetBrain brain;
        int tries, joinAt, playing;
        /** Patrulda hozir ikkinchi uchga ketyaptimi. */
        boolean returning;
        final NetFarm farm = new NetFarm();

        Member(String name, int number) {
            this.name = name;
            this.number = number;
        }
    }

    /** Bir bot haqida ekranga chiqadigan ma'lumot. */
    public record Row(String name, String label, int health, int food, boolean playing, double x, double y, double z, int load) {
    }

    /** Egasi hozir qaysi serverda; bir kishilik dunyoda yoki serverdan tashqarida null. */
    private static InetSocketAddress server() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return null;
        SocketAddress a = mc.getConnection().getConnection().getRemoteAddress();
        return a instanceof InetSocketAddress i && !mc.getConnection().getConnection().isMemoryConnection() ? i : null;
    }

    /** Uy tarmog'idagi yoki shu kompyuterdagi server. */
    public static boolean local() {
        InetSocketAddress a = server();
        InetAddress ip = a == null ? null : a.getAddress();
        return ip != null && (ip.isLoopbackAddress() || ip.isSiteLocalAddress() || ip.isLinkLocalAddress());
    }

    public static void start(String names) {
        InetSocketAddress a = server();
        if (a == null) throw new IllegalStateException("Bu botlar serverga kiradi. Bir kishilik dunyoda army modulini ishlating");
        address = a;
        ServerData d = Minecraft.getInstance().getCurrentServer();
        host = d == null ? a.getHostString() : ServerAddress.parseString(d.ip).getHost();
        prefix = names;
        order = NetBrain.Order.FOLLOW;
        point = null;
        farming = false;
        patrolEnd = null;
        lastJoin = ticks - JOIN_EVERY;
    }

    public static void stop() {
        for (Member m : TEAM) if (m.bot != null) m.bot.leave("tugadi");
        TEAM.clear();
        address = null;
    }

    public static boolean active() {
        return address != null;
    }

    public static void guard(boolean on) {
        guard = on;
    }

    /** Har klient tickida. {@code want} - nechta bot bo'lishi kerak. */
    public static void tick(int want) {
        ticks++;
        if (address == null) return;
        InetSocketAddress here = server();
        if (here == null || !here.equals(address)) {
            stop();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        NetBrain.payDebt();
        want = Math.max(0, Math.min(MAX, want));
        while (TEAM.size() > want) {
            Member m = TEAM.remove(TEAM.size() - 1);
            if (m.bot != null) m.bot.leave("tugadi");
        }
        while (TEAM.size() < want) {
            int n = TEAM.size() + 1;
            String owner = mc.player.getGameProfile().name();
            TEAM.add(new Member(dev.visudo.core.BotNames.offline(n - 1, prefix + "_" + n,
                name -> name.equalsIgnoreCase(owner) || TEAM.stream().anyMatch(m -> m.name.equalsIgnoreCase(name))), n));
        }
        Vec3 owner = mc.player.position();
        claimed.clear();
        for (int i = 0; i < TEAM.size(); i++) {
            Member m = TEAM.get((i + ticks) % TEAM.size()); // yo'l qidirish navbati har tickda siljiydi
            if (m.bot == null) join(m);
            else drive(m, mc, owner);
        }
    }

    private static void join(Member m) {
        if (m.tries < 0 || ticks < m.joinAt || ticks - lastJoin < JOIN_EVERY) return;
        lastJoin = ticks;
        m.bot = new NetBot(m.name, address, host, Minecraft.getInstance().getConnection().registryAccess());
        m.brain = new NetBrain(m.bot, m.number);
        m.brain.order = order == NetBrain.Order.GATHER ? NetBrain.Order.FOLLOW : order;
        m.playing = 0;
        m.bot.connect();
    }

    private static void drive(Member m, Minecraft mc, Vec3 owner) {
        NetBot b = m.bot;
        try {
            boolean ready = b.begin();
            if (b.phase == NetBot.Phase.CLOSED) {
                lost(m);
                return;
            }
            if (b.phase == NetBot.Phase.PLAYING && ++m.playing == 1) Chat.info(m.name + " serverga kirdi");
            if (m.playing == 1200) m.tries = 0;
            if (!ready) return;
            m.brain.guard = guard;
            boolean sent = point != null && m.brain.order == NetBrain.Order.FOLLOW;
            Object level = sent ? pointLevel : mc.level.dimension();
            boolean here = level.equals(b.dimension);
            boolean farm = farming && sent && here;
            Vec3 goal = farm ? m.farm.goal(b, point, claimed) : sent ? point : owner;
            if (sent && here && patrolEnd != null) {
                goal = m.returning ? patrolEnd : point;
                if (Math.hypot(goal.x - b.body.x, goal.z - b.body.z) < 5) m.returning = !m.returning;
            }
            m.brain.tick(here ? goal : null);
            // jang qilayotgan yoki ovqatlanayotgan bot ekinga tegmaydi
            if (farm && m.brain.label.equals(NetBrain.Order.FOLLOW.title)) m.farm.act(b);
            b.end();
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("visudo").warn("Network bot {} failed", m.name, e);
            b.leave("ichki xato: " + e.getClass().getSimpleName());
            lost(m);
        }
    }

    private static void lost(Member m) {
        String why = m.bot.why, low = why.toLowerCase(Locale.ROOT);
        m.bot = null;
        m.brain = null;
        for (String no : new String[] {"ban", "whitelist", "white-list", "online-mode", "verify", "not authenticated", "bot"}) {
            if (!low.contains(no)) continue;
            m.tries = -1; // server bizni istamaydi: qayta urinmaymiz
            Chat.error(m.name + " kira olmadi: " + why);
            return;
        }
        if (m.tries >= RETRY.length) {
            m.tries = -1;
            Chat.error(m.name + " qaytib kira olmadi: " + why);
            return;
        }
        m.joinAt = ticks + RETRY[m.tries++];
        Chat.info(m.name + " chiqib ketdi (" + why + "), qaytib kiradi");
    }

    // ---- buyruqlar ----

    private static int each(NetBrain.Order o, Block block) {
        order = o;
        point = null;
        farming = false;
        patrolEnd = null;
        int n = 0;
        for (Member m : TEAM) {
            m.returning = false;
            if (m.brain == null) continue;
            m.brain.give(o);
            m.brain.wanted = block;
            n++;
        }
        if (n == 0) throw new IllegalStateException("Hali bitta ham bot kirmagan");
        return n;
    }

    public static void follow() {
        each(NetBrain.Order.FOLLOW, null);
    }

    /** Hammasi shu joyga boradi, atrofida turadi va (himoya yoqiq bo'lsa) yaqin kelgan moblarni uradi. */
    public static void moveTo(Vec3 at) {
        each(NetBrain.Order.FOLLOW, null);
        point = at;
        pointLevel = Minecraft.getInstance().level.dimension();
    }

    /** Shu dalada pishgan ekinlarni yig'ib, qayta ekadi. */
    public static void farm(Vec3 center) {
        moveTo(center);
        farming = true;
    }

    /** Ikki joy orasida borib-kelib turadi; himoya yoqiq bo'lsa yo'lda moblarni uradi. */
    public static void patrol(Vec3 from, Vec3 to) {
        moveTo(from);
        patrolEnd = to;
    }

    public static void stay() {
        each(NetBrain.Order.STAY, null);
    }

    public static void gather(Block block) {
        each(NetBrain.Order.GATHER, block);
    }

    public static void give() {
        each(NetBrain.Order.GIVE, null);
    }

    public static List<Row> rows() {
        List<Row> out = new ArrayList<>();
        for (Member m : TEAM) {
            NetBot b = m.bot;
            if (b == null || b.phase != NetBot.Phase.PLAYING) {
                out.add(new Row(m.name, m.tries < 0 ? "Kira olmadi" : "Kirmoqda", 0, 0, false, 0, 0, 0, 0));
            } else {
                String label = point != null && m.brain.order == NetBrain.Order.FOLLOW
                    ? (farming ? "Dehqonchilik" : patrolEnd != null ? "Patrul" : "Belgilangan joyda") : m.brain.label;
                out.add(new Row(m.name, label, Math.round(b.health), b.food, true, b.body.x, b.body.y, b.body.z, m.brain.load()));
            }
        }
        return out;
    }
}
