package dev.visudo.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.visudo.core.SeedCracker.Clue;
import dev.visudo.core.SeedCracker.Kind;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/** Dunyo {@link Random} bilan (o'yindagi generator bilan bir xil) quriladi, sid esa faqat inshootlar joyidan topiladi. */
public class SeedCrackerTest {
    private static Random region(long seed, int rx, int rz, int salt) {
        return new Random(rx * 341873128712L + rz * 132897987541L + seed + salt);
    }

    private static Random look(long seed, int cx, int cz) {
        Random r = new Random(seed);
        long a = r.nextLong(), b = r.nextLong();
        return new Random(cx * a ^ cz * b ^ seed);
    }

    private static Clue clue(long seed, Kind k, int rx, int rz) {
        Random r = region(seed, rx, rz, k.salt);
        int x = rx * k.spacing + r.nextInt(k.room), z = rz * k.spacing + r.nextInt(k.room);
        Random l = look(seed, x, z);
        int[][] ways = switch (k) {
            case SHIPWRECK -> {
                int rot = l.nextInt(4), type = l.nextInt(20);
                yield new int[][] {{SeedCracker.INT, 4, rot, rot, SeedCracker.INT, 20, type, type}};
            }
            case RUINED_PORTAL -> { // bitta yoki ikkita son oldin sarflangan bo'lishi mumkin
                l.nextFloat();
                boolean giant = l.nextFloat() < 0.05f;
                int n = giant ? 3 : 10, type = l.nextInt(n), rot = l.nextInt(4);
                boolean mirror = l.nextFloat() < 0.5f;
                int[] tail = {SeedCracker.FLOAT, 50, giant ? 1 : 0, SeedCracker.INT, n, type, type, SeedCracker.INT, 4, rot, rot, SeedCracker.FLOAT, 500, mirror ? 1 : 0};
                int[][] w = new int[3][];
                for (int i = 0; i < 3; i++) {
                    w[i] = new int[tail.length + 2];
                    w[i][0] = SeedCracker.SKIP;
                    w[i][1] = i;
                    System.arraycopy(tail, 0, w[i], 2, tail.length);
                }
                yield w;
            }
            case VILLAGE, IGLOO -> {
                int rot = l.nextInt(4);
                yield new int[][] {{SeedCracker.INT, 4, rot, rot}};
            }
            default -> null;
        };
        return new Clue(k, x, z, ways);
    }

    private static final long[] SEEDS = {4242L, 20261226L, -7284950396281475123L, 981237918237981233L};

    @Test
    public void trueSeedFitsEveryClue() {
        for (long seed : SEEDS) {
            for (Kind k : Kind.values()) {
                if (k.room < 2) continue;
                for (int rx = -4; rx <= 4; rx++) {
                    for (int rz = -4; rz <= 4; rz++) {
                        Clue c = clue(seed, k, rx, rz);
                        assertTrue(k + " " + seed, SeedCracker.fits(seed, c));
                        assertTrue(k + " " + seed, SeedCracker.fits(seed & (1L << 48) - 1, c)); // yuqori 16 bitga bog'liq emas
                        assertArrayEquals(new int[] {c.x(), c.z()}, SeedCracker.place(seed, k, rx, rz));
                        assertTrue(k.allows(c.x(), c.z()));
                    }
                }
            }
        }
    }

    @Test
    public void findsSeedFromFourWrecksAndAPyramid() {
        for (long seed : SEEDS) {
            List<Clue> clues = List.of(clue(seed, Kind.SHIPWRECK, 0, 1), clue(seed, Kind.SHIPWRECK, -1, 1), clue(seed, Kind.SHIPWRECK, 2, -1), clue(seed, Kind.DESERT_PYRAMID, 1, 0),
                clue(seed, Kind.RUINED_PORTAL, 0, 0));
            assertTrue(SeedCracker.ready(clues));
            long[] r = SeedCracker.crack(clues, 2, 100, () -> false, null);
            assertEquals(1, r.length);
            assertEquals(seed & (1L << 48) - 1, r[0]);
        }
    }

    @Test
    public void aWrongClueIsFoundAndDropped() {
        long seed = SEEDS[2];
        List<Clue> clues = new ArrayList<>(List.of(clue(seed, Kind.DESERT_PYRAMID, 0, 1), clue(seed, Kind.DESERT_PYRAMID, -1, 1), clue(seed, Kind.SHIPWRECK, 2, -1), clue(seed, Kind.SHIPWRECK, 1, 3),
            clue(seed, Kind.RUINED_PORTAL, 0, 0), clue(seed, Kind.VILLAGE, 1, 1)));
        Clue good = clue(seed, Kind.IGLOO, 3, 3);
        clues.add(new Clue(Kind.IGLOO, good.x() == 96 ? 97 : good.x() - 1, good.z(), null));
        int[] dropped = new int[1];
        long[] r = SeedCracker.solve(clues, 2, 100, () -> false, null, dropped);
        assertEquals(1, r.length);
        assertEquals(seed & (1L << 48) - 1, r[0]);
        assertEquals(clues.size() - 1, dropped[0]);
    }

    @Test
    public void saysWhenItKnowsTooLittle() {
        long seed = SEEDS[1];
        List<Clue> clues = new ArrayList<>(List.of(clue(seed, Kind.SHIPWRECK, 0, 1), clue(seed, Kind.VILLAGE, 0, 1)));
        assertFalse(SeedCracker.ready(clues));
        // faqat toq bo'luvchili inshootlar: ma'lumot yetsa ham, hisoblash juda uzoq
        clues.clear();
        for (int i = 0; i < 8; i++) clues.add(clue(seed, Kind.RUINED_PORTAL, i, 0));
        assertTrue(SeedCracker.bits(clues) > SeedCracker.ENOUGH);
        assertFalse(SeedCracker.ready(clues));
    }

    @Test
    public void mineshaftAndFortressChoiceMatchTheGame() {
        long seed = SEEDS[3];
        int shafts = 0;
        for (int x = -60; x < 60; x++) {
            for (int z = -60; z < 60; z++) {
                boolean want = look(seed, x, z).nextDouble() < 0.004;
                assertEquals(want, SeedCracker.mineshaft(seed, x, z));
                assertEquals(look(seed, x, z).nextInt(5) < 2, SeedCracker.fortress(seed, x, z));
                if (want) shafts++;
            }
        }
        assertTrue(shafts > 30 && shafts < 90);
    }
}
