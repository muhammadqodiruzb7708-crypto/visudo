package dev.visudo.client.army;

import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/**
 * Tajriba: tekshiruvchi haqiqiy sidni biladi va botlarni har xil inshootlar yoniga olib boradi. Bot inshootni ko'zi bilan ko'rib,
 * turi va chunkini to'g'ri aytishi kerak; oxirida o'zi hisoblagan sid haqiqiysi bilan solishtiriladi.
 */
final class RelicLab {
    private static final int EACH = Integer.getInteger("lab.each", 5), LIMIT = 1500, BOTS = 6;
    private static final Map<String, String> KINDS = Map.of("shipwrecks", "SHIPWRECK", "ocean_ruins", "OCEAN_RUIN", "desert_pyramids", "DESERT_PYRAMID", "igloos", "IGLOO", "jungle_temples", "JUNGLE_TEMPLE",
        "swamp_huts", "SWAMP_HUT", "villages", "VILLAGE", "ruined_portals", "RUINED_PORTAL", "fortress", "FORTRESS");

    private record Job(SeedMap.Spot spot, int start) {
    }

    private final List<SeedMap.Spot> todo = new ArrayList<>();
    private final Map<String, Job> now = new LinkedHashMap<>();
    private final Map<String, int[]> result = new TreeMap<>();
    private boolean ready;

    boolean tick(MinecraftServer s, ServerLevel lv, int t) {
        int tick = t;
        if (t == 60) for (int i = 0; i < BOTS; i++) ArmyHub.submit(JsonParser.parseString("{\"type\":\"spawn\",\"role\":\"soldier\",\"count\":1}").getAsJsonObject());
        if (t < 90) return false;
        if (!ready) {
            ready = true;
            Surveyor.forever = true;
            String only = System.getProperty("lab.kinds", "");
            Map<String, Integer> n = new TreeMap<>();
            for (SeedMap.Spot p : SeedMap.of(s).spots(lv.getSeed(), 0, 0, EACH)) {
                if (p.nether() || !KINDS.containsKey(p.kind()) || !only.isEmpty() && !only.contains(p.kind())) continue;
                todo.add(p);
                n.merge(p.kind(), 1, Integer::sum);
            }
            System.out.println("RELICS to visit " + n + " seed " + lv.getSeed() + " low " + (lv.getSeed() & (1L << 48) - 1));
            shapes(s, lv);
            plans(s, lv);
        }
        // boti halok bo'lib, qaytmagan ish kutib qolmasin
        now.entrySet().removeIf(e -> {
            if (tick - e.getValue().start <= LIMIT + 400) return false;
            result.computeIfAbsent(e.getValue().spot.kind(), k -> new int[3])[2]++;
            return true;
        });
        for (Unit u : ArmyHub.unitsForTest()) {
            if (u.bot == null) continue;
            Job j = now.get(u.id);
            if (j == null) {
                if (todo.isEmpty()) continue;
                SeedMap.Spot p = todo.removeFirst();
                now.put(u.id, new Job(p, t));
                lv.getChunk(p.x() >> 4, p.z() >> 4);
                double x = p.x() + 26, z = p.z() + 10;
                lv.getChunk((int) x >> 4, (int) z >> 4);
                u.setOrder(dev.visudo.army.OrderKind.SCOUT);
                u.survey = new Surveyor.State();
                u.tx = p.x();
                u.tz = p.z();
                u.radius = 300;
                u.bot.warp(lv, x, Pilot.surfaceY(lv, x, z, 80) + 1, z);
                continue;
            }
            SeedMap.Spot p = j.spot;
            int cx = p.x() >> 4, cz = p.z() >> 4;
            Atlas a = Atlas.get();
            String kind = KINDS.get(p.kind()), got = null;
            for (Atlas.Relic r : a.relics) if (r.clue().kind().name().equals(kind) && Math.hypot(r.x() - p.x(), r.z() - p.z()) < 80) got = r.clue().x() == cx && r.clue().z() == cz ? "ok" : "WRONG " + r.clue().x() + " " + r.clue().z() + " " + r.look();
            if (got != null || t - j.start > LIMIT) {
                int[] c = result.computeIfAbsent(p.kind(), k -> new int[3]);
                c[got == null ? 2 : got.equals("ok") ? 0 : 1]++;
                StringBuilder why = new StringBuilder();
                if (got == null) {
                    for (Atlas.Suspect q : a.suspects) if (q.far(p.x(), p.z()) < 60) {
                        Map<Byte, Integer> by = new TreeMap<>();
                        for (byte b : q.seen.values()) by.merge(b, 1, Integer::sum);
                        why.append(" suspect ").append(q.at.toShortString()).append(" seen ").append(by).append(q.closed ? " closed" : "").append(q.seen.size() > 8 ? a.explain(q) : "");
                    }
                    if (why.isEmpty()) why.append(" nothing noticed; real ").append(real(lv, cx, cz));
                }
                System.out.println("RELICS " + p.kind() + " " + p.x() + " " + p.z() + " " + (got == null ? "not recognised" : got) + " after " + (t - j.start) + why);
                now.remove(u.id);
            }
        }
        if (t % 1000 == 0) System.out.println("RELICS t=" + t + " " + Atlas.get().status + " " + s.getAverageTickTimeNanos() / 1000000 + "ms " + now.values());
        if (!todo.isEmpty() || !now.isEmpty()) return false;
        result.forEach((k, v) -> System.out.println("RELICS result " + k + ": right " + v[0] + ", wrong " + v[1] + ", missed " + v[2]));
        Atlas a = Atlas.get();
        System.out.println("RELICS seed real " + lv.getSeed() + " low " + (lv.getSeed() & (1L << 48) - 1) + " found " + a.full + " low " + a.low + " " + a.status + " relics " + a.relics.size() + " biomes " + a.biomes.size());
        return true;
    }

    /** Shakllar to'g'rimi: inshootning hamma bloki berilsa, tanishi shart (ko'z bu yerda ishlatilmaydi). */
    private void shapes(MinecraftServer s, ServerLevel lv) {
        Relics r = new Relics(lv);
        Map<String, int[]> n = new TreeMap<>();
        for (SeedMap.Spot p : todo) {
            int cx = p.x() >> 4, cz = p.z() >> 4;
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) lv.getChunk(cx + x, cz + z);
            net.minecraft.world.level.levelgen.structure.BoundingBox box = null;
            String first = "";
            for (var st : lv.structureManager().startsForStructure(new net.minecraft.world.level.ChunkPos(cx, cz), x -> true)) {
                String type = net.minecraft.core.registries.BuiltInRegistries.STRUCTURE_TYPE.getKey(st.getStructure().type()).getPath();
                if (st.getChunkPos().x != cx || st.getChunkPos().z != cz || type.equals("mineshaft")) continue;
                box = st.getBoundingBox();
                first = st.getPieces().getFirst().toString() + " " + st.getPieces().getFirst().getBoundingBox();
            }
            int[] c = n.computeIfAbsent(p.kind(), k -> new int[3]);
            if (box == null) {
                c[2]++;
                continue;
            }
            it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap seen = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();
            for (BlockPos q : BlockPos.betweenClosed(Math.max(box.minX(), p.x() - 40), lv.getMinY() + 1, Math.max(box.minZ(), p.z() - 40), Math.min(box.maxX(), p.x() + 40), 200, Math.min(box.maxZ(), p.z() + 40))) {
                byte b = Relics.cat(lv.getBlockState(q));
                if (b != 0 && b < Relics.WEAK) seen.put(q.asLong(), b);
            }
            Relics.Match m = r.match(seen, false);
            boolean ok = m != null && m.clue().x() == cx && m.clue().z() == cz;
            c[ok ? 0 : 1]++;
            boolean fits = ok && dev.visudo.core.SeedCracker.fits(lv.getSeed(), m.clue());
            if (!ok || !fits) System.out.println("RELICS shape " + p.kind() + " chunk corner " + cx * 16 + " " + cz * 16 + (ok ? " LOOK DOES NOT FIT SEED " + m.name() : " got " + (m == null ? "nothing" : m.clue().kind() + " " + m.clue().x() * 16 + " " + m.clue().z() * 16)) + " blocks " + seen.size() + " first " + first + " " + r.explain(seen, false));
        }
        n.forEach((k, v) -> System.out.println("RELICS shapes " + k + ": right " + v[0] + ", wrong " + v[1] + ", not there " + v[2]));
    }

    /** Siddan hisoblangan portal xonasi va spawnerlar dunyodagisi bilan bir xilmi. */
    private static void plans(MinecraftServer s, ServerLevel lv) {
        SeedMap map = SeedMap.of(s);
        int[] n = new int[4];
        for (SeedMap.Spot p : map.spots(lv.getSeed(), 0, 0, 3)) {
            boolean fort = p.kind().equals("fortress");
            if (!fort && !p.kind().equals("strongholds")) continue;
            ServerLevel in = fort ? s.getLevel(net.minecraft.world.level.Level.NETHER) : lv;
            net.minecraft.world.level.ChunkPos c = new net.minecraft.world.level.ChunkPos(p.x() >> 4, p.z() >> 4);
            List<BlockPos> plan = map.rooms(lv.getSeed(), c, fort);
            for (BlockPos q : plan) {
                in.getChunk(q);
                boolean ok = fort ? in.getBlockState(q).is(net.minecraft.world.level.block.Blocks.SPAWNER)
                    : BlockPos.betweenClosedStream(q.offset(-6, 0, -6), q.offset(6, 4, 6)).filter(b -> in.getBlockState(b).is(net.minecraft.world.level.block.Blocks.END_PORTAL_FRAME)).count() >= 4;
                n[fort ? ok ? 0 : 1 : ok ? 2 : 3]++;
                if (!ok) System.out.println("RELICS plan wrong " + p + " " + q.toShortString() + " " + in.getBlockState(q));
            }
            if (plan.isEmpty()) System.out.println("RELICS plan empty " + p);
        }
        System.out.println("RELICS plans: spawners right " + n[0] + " wrong " + n[1] + ", portal rooms right " + n[2] + " wrong " + n[3]);
    }

    private static String real(ServerLevel lv, int cx, int cz) {
        StringBuilder o = new StringBuilder();
        for (var st : lv.structureManager().startsForStructure(new net.minecraft.world.level.ChunkPos(cx, cz), x -> true)) o.append(st.getBoundingBox()).append(' ');
        return o.toString();
    }
}
