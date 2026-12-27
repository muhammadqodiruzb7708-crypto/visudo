package dev.visudo.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Dunyo sidini inshootlar joyidan hisoblaydi. O'yin har bir hudud (masalan 24x24 chunk) uchun sid va hudud raqamidan tasodifiy son
 * chiqarib, inshootni o'sha hududning bitta chunkiga qo'yadi; burilishi va turi ham shu siddan. Demak ko'rilgan har bir inshoot
 * sid haqida bir necha bit aytadi, to'rt-besh tasi yetarli. Bu yerda sidning pastki 48 biti topiladi: inshootlar joyi faqat shularga
 * bog'liq. Yuqori 16 bit biomlardan aniqlanadi (army/SeedMap). Minecraft sinflaridan xoli.
 */
public final class SeedCracker {
    /** Hudud kengligi, hududlar orasidagi bo'sh chekka va tuz - o'yinning ochiq qoidalari (data/minecraft/worldgen/structure_set). */
    public enum Kind {
        SHIPWRECK("Cho'kkan kema", 24, 4, 165745295),
        OCEAN_RUIN("Suv osti xarobasi", 20, 8, 14357621),
        DESERT_PYRAMID("Cho'l piramidasi", 32, 8, 14357617),
        IGLOO("Iglu", 32, 8, 14357618),
        JUNGLE_TEMPLE("O'rmon ibodatxonasi", 32, 8, 14357619),
        SWAMP_HUT("Jodugar uyi", 32, 8, 14357620),
        VILLAGE("Qishloq", 34, 8, 10387312),
        RUINED_PORTAL("Vayrona portal", 40, 15, 34222645),
        NETHER_PORTAL("Netherdagi vayrona portal", 40, 15, 34222645),
        FORTRESS("Nether qal'asi", 27, 4, 30084232),
        MINESHAFT("Tashlandiq shaxta", 1, 0, 0);

        public final String title;
        public final int spacing, room, salt;

        Kind(String title, int spacing, int separation, int salt) {
            this.title = title;
            this.spacing = spacing;
            this.room = spacing - separation;
            this.salt = salt;
        }

        /** Chunk o'z hududida yo'l qo'yilgan joydami (chekkadagi bo'sh yo'lakda inshoot bo'lmaydi). */
        public boolean allows(int cx, int cz) {
            return Math.floorMod(cx, spacing) < room && Math.floorMod(cz, spacing) < room;
        }
    }

    /** Amallar: qolgan sonlar - argumentlari. */
    public static final int SKIP = 0, INT = 1, FLOAT = 2, DOUBLE = 3;

    /**
     * Bitta kuzatuv: tur, chunk va inshootning ko'rinishi. {@code ways} - ko'rinishni beradigan tasodifiy sonlar ketma-ketligi
     * (bir nechta bo'lsa, istalgan biri): {SKIP, n}, {INT, chegara, dan, gacha}, {FLOAT, mingdan, 1 kichik / 0 katta}, {DOUBLE, mingdan, ...}.
     */
    public record Clue(Kind kind, int x, int z, int[][] ways) {
        public Clue {
            if (ways == null) ways = new int[0][];
        }

        public int regionX() {
            return Math.floorDiv(x, kind.spacing);
        }

        public int regionZ() {
            return Math.floorDiv(z, kind.spacing);
        }

        /** Shu kuzatuv sid haqida necha bit aytadi. */
        public double bits() {
            double share = 0;
            for (int[] w : ways) share += SeedCracker.share(w);
            return 2 * log2(kind.room) + (ways.length == 0 ? 0 : -log2(Math.min(1, share)));
        }
    }

    private static final long A = 0x5DEECE66DL, C = 0xBL, MASK = (1L << 48) - 1, INV = 0xDFE05BCB1365L;
    private static final long RX = 341873128712L, RZ = 132897987541L;
    /** Hisoblash boshlanadigan eng kam ma'lumot va eng ko'p ish (taxminan shuncha qadam). */
    public static final double ENOUGH = 49, LIMIT = 1.2e12;

    private SeedCracker() {
    }

    private static double log2(double v) {
        return Math.log(v) / Math.log(2);
    }

    private static double share(int[] w) {
        double p = 1;
        for (int i = 0; i < w.length; ) {
            switch (w[i]) {
                case SKIP -> i += 2;
                case INT -> {
                    p *= (w[i + 3] - w[i + 2] + 1) / (double) w[i + 1];
                    i += 4;
                }
                default -> {
                    p *= w[i + 2] == 1 ? w[i + 1] / 1000.0 : 1 - w[i + 1] / 1000.0;
                    i += 3;
                }
            }
        }
        return p;
    }

    // ---- bitta sidni tekshirish ----

    private static long region(Clue c) {
        return c.regionX() * RX + c.regionZ() * RZ + c.kind.salt;
    }

    private static int bounded(long state, int n) {
        int u = (int) (state >>> 17);
        return (n & n - 1) == 0 ? (int) ((long) n * u >> 31) : u % n;
    }

    /** Shu sidda ko'rilgan inshoot aynan shu yerda va shu ko'rinishda bo'larmidi. */
    public static boolean fits(long seed, Clue c) {
        Kind k = c.kind;
        if (k.room > 1) {
            long s = (seed + region(c) ^ A) & MASK;
            s = s * A + C & MASK;
            if (bounded(s, k.room) != Math.floorMod(c.x, k.spacing)) return false;
            s = s * A + C & MASK;
            if (bounded(s, k.room) != Math.floorMod(c.z, k.spacing)) return false;
        }
        return c.ways.length == 0 || looks(seed, c);
    }

    private static boolean looks(long seed, Clue c) {
        long s = (seed ^ A) & MASK;
        long[] m = new long[2];
        for (int i = 0; i < 2; i++) {
            s = s * A + C & MASK;
            long hi = (int) (s >>> 16);
            s = s * A + C & MASK;
            m[i] = (hi << 32) + (int) (s >>> 16);
        }
        // sid 48 bit bilan ham to'g'ri: natijaning faqat pastki 48 biti ishlatiladi
        long start = (c.x * m[0] ^ c.z * m[1] ^ seed) ^ A;
        for (int[] w : c.ways) if (way(start & MASK, w)) return true;
        return false;
    }

    private static boolean way(long s, int[] w) {
        for (int i = 0; i < w.length; ) {
            switch (w[i]) {
                case SKIP -> {
                    for (int k = 0; k < w[i + 1]; k++) s = s * A + C & MASK;
                    i += 2;
                }
                case INT -> {
                    s = s * A + C & MASK;
                    int v = bounded(s, w[i + 1]);
                    if (v < w[i + 2] || v > w[i + 3]) return false;
                    i += 4;
                }
                case FLOAT -> {
                    s = s * A + C & MASK;
                    if ((int) (s >>> 24) * 0x1.0p-24f < w[i + 1] / 1000f != (w[i + 2] == 1)) return false;
                    i += 3;
                }
                default -> {
                    s = s * A + C & MASK;
                    long hi = s >>> 22;
                    s = s * A + C & MASK;
                    if (((hi << 27) + (s >>> 21)) * 0x1.0p-53 < w[i + 1] / 1000.0 != (w[i + 2] == 1)) return false;
                    i += 3;
                }
            }
        }
        return true;
    }

    // ---- reja ----

    private static int even(Kind k) {
        return (k.room & k.room - 1) == 0 ? 0 : Integer.numberOfTrailingZeros(k.room);
    }

    private static int lowBits(Collection<Clue> clues) {
        int e = 0;
        for (Clue c : clues) e = Math.max(e, even(c.kind));
        return 17 + e;
    }

    public static double bits(Collection<Clue> clues) {
        double b = 0;
        for (Clue c : clues) b += c.bits();
        return b;
    }

    /** Taxminiy ish: tekshiriladigan qadamlar soni. */
    public static double work(Collection<Clue> clues) {
        Clue base = base(clues);
        if (base == null) return Double.POSITIVE_INFINITY;
        int low = lowBits(clues);
        double left = low;
        for (Clue c : clues) left -= 2 * even(c.kind);
        return Math.pow(2, Math.max(0, left)) * Math.pow(2, 31) / step(base, low);
    }

    /** Ma'lumot yetarli va hisob ham ko'tarilarli darajada tez. */
    public static boolean ready(Collection<Clue> clues) {
        return bits(clues) >= ENOUGH && work(clues) <= LIMIT;
    }

    private static long step(Clue base, int low) {
        int odd = base.kind.room >> even(base.kind);
        return (long) odd << Math.max(even(base.kind), low - 17);
    }

    /** Sanash boshlanadigan kuzatuv: toq bo'luvchisi eng katta bo'lgani eng katta qadam beradi. */
    private static Clue base(Collection<Clue> clues) {
        Clue best = null;
        for (Clue c : clues) {
            if (c.kind.room <= 1 || (c.kind.room & c.kind.room - 1) == 0) continue;
            if (best == null || c.kind.room >> even(c.kind) > best.kind.room >> even(best.kind)) best = c;
        }
        return best;
    }

    // ---- hisoblash ----

    /**
     * Hamma kuzatuvga mos sidlarning pastki 48 biti ({@code max} tagacha). Yolg'on kuzatuv bo'lsa, ro'yxat bo'sh chiqadi.
     */
    public static long[] crack(List<Clue> clues, int threads, int max, BooleanSupplier stop, DoubleConsumer progress) {
        Clue base = base(clues);
        if (base == null) return new long[0];
        int low = lowBits(clues);
        int[] lows = lows(clues, low);
        List<Clue> rest = new ArrayList<>(clues);
        rest.remove(base);
        rest.sort(Comparator.comparingDouble(c -> -c.kind.room)); // avval ko'pini tashlab yuboradigani
        Clue[] order = rest.toArray(new Clue[0]);
        List<Long> found = new ArrayList<>();
        AtomicInteger next = new AtomicInteger();
        Runnable job = () -> {
            for (int i; (i = next.getAndIncrement()) < lows.length && !stop.getAsBoolean(); ) {
                sweep(lows[i], low, base, order, found, max);
                if (progress != null) progress.accept((i + 1.0) / lows.length);
            }
        };
        List<Thread> pool = new ArrayList<>();
        for (int i = 1; i < threads; i++) {
            Thread t = new Thread(job, "visudo-seed-" + i);
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
            pool.add(t);
        }
        job.run();
        try {
            for (Thread t : pool) t.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (found) {
            return found.stream().mapToLong(Long::longValue).sorted().toArray();
        }
    }

    /** Pastki bitlar alohida topiladi: bo'luvchisi juft bo'lgan inshoot joyining toq-juftligi faqat shularga bog'liq. */
    private static int[] lows(List<Clue> clues, int low) {
        int size = 1 << low, n = 0;
        int[] out = new int[1024];
        long mask = size - 1;
        List<long[]> tests = new ArrayList<>();
        for (Clue c : clues) {
            int e = even(c.kind);
            if (e > 0) tests.add(new long[] {region(c) & mask, (1 << e) - 1, Math.floorMod(c.x, c.kind.spacing), Math.floorMod(c.z, c.kind.spacing)});
        }
        next:
        for (int s = 0; s < size; s++) {
            for (long[] t : tests) {
                long v = (s + t[0] ^ A) * A + C;
                if (((v & mask) >>> 17 & t[1]) != (t[2] & t[1])) continue next;
                v = v * A + C;
                if (((v & mask) >>> 17 & t[1]) != (t[3] & t[1])) continue next;
            }
            if (n == out.length) out = Arrays.copyOf(out, n * 2);
            out[n++] = s;
        }
        return Arrays.copyOf(out, n);
    }

    private static void sweep(int lowSeed, int low, Clue base, Clue[] rest, List<Long> found, int max) {
        long reg = region(base), lowMask = (1L << low) - 1;
        int room = base.kind.room, wantX = Math.floorMod(base.x, base.kind.spacing), wantZ = Math.floorMod(base.z, base.kind.spacing);
        long first = ((lowSeed + reg ^ A) * A + C) & lowMask; // birinchi sonning pastki bitlari ma'lum
        long tail = first & (1L << 17) - 1, known = first >>> 17, knownMask = lowMask >>> 17, step = step(base, low);
        long u = -1;
        for (long v = wantX; v < step + room; v += room) {
            if ((v & knownMask) == known) {
                u = v;
                break;
            }
        }
        if (u < 0) return;
        // ikkinchi son birinchisidan chiziqli: qadam qo'shib boriladi, bo'lish o'rniga ko'paytirish
        long s2 = ((u << 17 | tail) * A + C) & MASK, add = (step << 17) * A & MASK, magic = (1L << 36) / room + 1;
        for (; u < 1L << 31; u += step, s2 = s2 + add & MASK) {
            long v = s2 >>> 17;
            if (v - (v * magic >>> 36) * room != wantZ) continue;
            long seed = ((u << 17 | tail) - C) * INV & MASK;
            seed = (seed ^ A) - reg & MASK;
            if (!all(seed, rest) || base.ways.length > 0 && !looks(seed, base)) continue;
            synchronized (found) {
                if (found.size() < max) found.add(seed);
            }
        }
    }

    private static boolean all(long seed, Clue[] rest) {
        for (Clue c : rest) if (!fits(seed, c)) return false;
        return true;
    }

    /**
     * Bitta kuzatuv xato bo'lsa ham topadi: hammasi bilan natija chiqmasa, navbat bilan bittadan tashlab ko'radi. Tashlangan
     * kuzatuv raqami {@code dropped[0]} ga yoziladi (-1 - hammasi to'g'ri).
     */
    public static long[] solve(List<Clue> clues, int threads, int max, BooleanSupplier stop, DoubleConsumer progress, int[] dropped) {
        dropped[0] = -1;
        long[] r = crack(clues, threads, max, stop, progress);
        if (r.length > 0) return r;
        for (int i = 0; i < clues.size() && !stop.getAsBoolean(); i++) {
            List<Clue> fewer = new ArrayList<>(clues);
            fewer.remove(i);
            if (!ready(fewer)) continue;
            r = crack(fewer, threads, max, stop, progress);
            if (r.length == 0) continue;
            dropped[0] = i;
            return r;
        }
        return new long[0];
    }

    /** Shu hududda shu turdagi inshoot turishi mumkin bo'lgan yagona chunk: {x, z}. */
    public static int[] place(long seed, Kind k, int regionX, int regionZ) {
        long s = (seed + regionX * RX + regionZ * RZ + k.salt ^ A) & MASK;
        s = s * A + C & MASK;
        int x = bounded(s, k.room);
        s = s * A + C & MASK;
        return new int[] {regionX * k.spacing + x, regionZ * k.spacing + bounded(s, k.room)};
    }

    /** Nether hududidagi inshoot qal'ami (aks holda bastion). */
    public static boolean fortress(long seed, int cx, int cz) {
        return looks(seed, new Clue(Kind.FORTRESS, cx, cz, new int[][] {{INT, 5, 0, 1}}));
    }

    /** Shu chunkdan shaxta boshlanadimi. */
    public static boolean mineshaft(long seed, int cx, int cz) {
        return looks(seed, new Clue(Kind.MINESHAFT, cx, cz, new int[][] {{DOUBLE, 4, 1}}));
    }
}
