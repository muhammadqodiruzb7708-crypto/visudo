package dev.visudo.client.army;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.LoggerFactory;

/**
 * Mod bilan keladigan tayyor ferma chizmalari. Hammasi o'yin testida qurilib, ishlashi tekshirilgan. Birinchi ochilishda
 * {@code visudo/schematics} papkasiga yoziladi, keyin oddiy chizma kabi buriladi va quriladi.
 */
final class Farms {
    private static final Map<String, Farm> ALL = Map.of("ferma-shakarqamish", cane(), "ferma-dala", field(), "ferma-tajriba", tower());
    private static boolean done;

    private static final class Farm {
        final int w, h, l;
        final Map<Integer, String> cells = new HashMap<>();

        Farm(int w, int h, int l) {
            this.w = w;
            this.h = h;
            this.l = l;
        }

        void put(int x, int y, int z, String state) {
            if (x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= l) throw new IllegalArgumentException(x + " " + y + " " + z);
            if (state == null) cells.remove((y * l + z) * w + x);
            else cells.put((y * l + z) * w + x, "minecraft:" + state);
        }

        void fill(int x1, int y1, int z1, int x2, int y2, int z2, String state) {
            for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) for (int x = x1; x <= x2; x++) put(x, y, z, state);
        }
    }

    private Farms() {
    }

    static synchronized void install() {
        if (done) return;
        done = true;
        ALL.forEach((name, f) -> {
            Path file = Blueprints.dir().resolve(name + ".schem");
            if (Files.exists(file)) return; // o'yinchi o'zgartirgan bo'lishi mumkin
            try {
                SchematicFile.write(file, f.w, f.h, f.l, (x, y, z) -> {
                    String s = f.cells.get((y * f.l + z) * f.w + x);
                    return s == null ? Blocks.AIR.defaultBlockState() : state(s);
                }, (x, y, z) -> null);
            } catch (IOException | RuntimeException e) {
                LoggerFactory.getLogger("visudo").warn("Could not write the farm {}", name, e);
            }
        });
    }

    private static BlockState state(String s) {
        try {
            return net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(net.minecraft.core.registries.BuiltInRegistries.BLOCK, s, false).blockState();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IllegalArgumentException(s, e);
        }
    }

    /**
     * Shakarqamish: qamish uchinchi blokka yetganda kuzatuvchi sezadi, porshen kesadi, suv hosilni voronkaga olib boradi.
     * Kesim (z): 0 redstone, 1 porshen va kuzatuvchi, 2 qamish, 3 suv, 4 oyna.
     */
    private static Farm cane() {
        Farm f = new Farm(11, 5, 5);
        f.fill(0, 0, 0, 10, 0, 4, "smooth_stone");
        f.fill(0, 1, 0, 10, 1, 1, "smooth_stone");
        f.fill(1, 1, 2, 8, 1, 2, "dirt");
        f.fill(9, 1, 2, 10, 1, 2, "smooth_stone");
        f.fill(0, 1, 4, 10, 1, 4, "smooth_stone");
        f.put(1, 1, 3, "water[level=0]"); // 8 blokka oqadi, oxirgi katagi ostida voronka
        f.fill(0, 1, 2, 0, 1, 3, "smooth_stone"); // usiz suv chekkadan tashqariga oqib ketadi
        f.put(8, 0, 3, "hopper[enabled=true,facing=east]");
        f.put(9, 0, 3, "hopper[enabled=true,facing=east]");
        f.put(10, 0, 3, "chest[facing=east,type=single,waterlogged=false]");
        f.put(10, 1, 3, "glass"); // oyna sandiqni ochishga xalaqit bermaydi
        f.fill(1, 2, 1, 8, 2, 1, "smooth_stone");
        f.fill(1, 3, 0, 8, 3, 0, "smooth_stone");
        for (int x = 1; x <= 8; x++) {
            f.put(x, 2, 2, "sugar_cane[age=0]");
            f.put(x, 3, 1, "piston[extended=false,facing=south]");
            f.put(x, 4, 1, "observer[facing=south,powered=false]");
            f.put(x, 4, 0, "redstone_wire[east=" + (x < 8 ? "side" : "none") + ",north=none,power=0,south=side,west=" + (x > 1 ? "side" : "none") + "]");
        }
        f.fill(0, 2, 4, 9, 4, 4, "glass");
        f.fill(0, 2, 2, 0, 4, 3, "glass");
        f.fill(9, 2, 2, 9, 4, 3, "glass");
        return f;
    }

    /** Dala: 9x9 haydalgan yer, o'rtasida suv, atrofida panjara, chekkasida sandiq. Ishchi "dehqonchilik" buyrug'i bilan ishlaydi. */
    private static Farm field() {
        Farm f = new Farm(11, 3, 12);
        f.fill(0, 0, 0, 10, 0, 11, "dirt");
        f.fill(1, 0, 1, 9, 0, 9, "farmland[moisture=7]");
        f.put(5, 0, 5, "water[level=0]");
        for (int x = 0; x < 11; x++) for (int z = 0; z < 11; z++) {
            boolean edge = x == 0 || z == 0 || x == 10 || z == 10;
            if (!edge && !(x == 5 && z == 5)) f.put(x, 1, z, x < 4 ? "wheat[age=0]" : x < 7 ? "carrots[age=0]" : "potatoes[age=0]");
            if (edge) f.put(x, 1, z, fence(x > 0 && (z == 0 || z == 10), x < 10 && (z == 0 || z == 10), z > 0 && (x == 0 || x == 10), z < 10 && (x == 0 || x == 10)));
        }
        f.put(5, 1, 10, "oak_fence_gate[facing=south,in_wall=false,open=false,powered=false]");
        f.put(5, 1, 5, "oak_slab[type=top,waterlogged=false]"); // suvga tushib ketmaslik uchun
        f.put(5, 2, 5, "torch");
        for (int[] c : new int[][] {{0, 0}, {10, 0}, {0, 10}, {10, 10}}) f.put(c[0], 2, c[1], "torch");
        f.put(7, 1, 11, "chest[facing=south,type=single,waterlogged=false]");
        return f;
    }

    private static String fence(boolean west, boolean east, boolean north, boolean south) {
        return "oak_fence[east=" + east + ",north=" + north + ",south=" + south + ",waterlogged=false,west=" + west + "]";
    }

    /**
     * Tajriba (level) fermasi: qorong'i xonada paydo bo'lgan moblar suv yo'lagiga tushadi, suv ularni o'rtadagi quduqqa oqizadi,
     * pastda jonining ozgina qismi qoladi va bir zarbada yiqiladi. Narsalar voronkalar orqali sandiqqa tushadi.
     */
    private static Farm tower() {
        int n = 20, c = 9, water = 22; // tashqi o'lcham, quduq burchagi, suv sathi
        Farm f = new Farm(n, water + 6, n);
        String b = "cobblestone";
        // quduq devori va zarba tirqishi (janub tomonda)
        f.fill(c - 1, 0, c - 1, c + 2, 0, c + 2, b);
        for (int y = 1; y < water; y++) {
            f.fill(c - 1, y, c - 1, c + 2, y, c + 2, b);
            f.fill(c, y, c, c + 1, y, c + 1, null);
        }
        f.fill(c, 1, c + 2, c + 1, 1, c + 2, "cobblestone_slab[type=bottom,waterlogged=false]");
        f.fill(c, 2, c + 2, c + 1, 2, c + 2, "cobblestone_slab[type=top,waterlogged=false]");
        // quduq tubi: to'rt voronka bir-biriga, oxirgisi sharqdagi sandiqqa
        f.put(c, 0, c, "hopper[enabled=true,facing=east]");
        f.put(c, 0, c + 1, "hopper[enabled=true,facing=east]");
        f.put(c + 1, 0, c + 1, "hopper[enabled=true,facing=north]");
        f.put(c + 1, 0, c, "hopper[enabled=true,facing=east]");
        f.put(c + 2, 0, c, "chest[facing=east,type=single,waterlogged=false]");
        f.put(c + 2, 1, c, "glass");
        // yo'laklar: tubi, suvi va ustidagi ochiq lyuklar (mob ularni yer deb o'ylaydi)
        int fl = water - 1, top = water + 1;
        f.fill(0, fl, 0, n - 1, fl, n - 1, null);
        for (int i = 1; i < n - 1; i++) {
            if (i == c || i == c + 1) continue;
            for (int k = c; k <= c + 1; k++) {
                f.put(i, fl, k, b);
                f.put(k, fl, i, b);
                f.put(i, top, k, "oak_trapdoor[facing=" + (k == c ? "south" : "north") + ",half=top,open=true,powered=false,waterlogged=false]");
                f.put(k, top, i, "oak_trapdoor[facing=" + (k == c ? "east" : "west") + ",half=top,open=true,powered=false,waterlogged=false]");
            }
        }
        for (int k = c; k <= c + 1; k++) {
            f.put(1, water, k, "water[level=0]");
            f.put(n - 2, water, k, "water[level=0]");
            f.put(k, water, 1, "water[level=0]");
            f.put(k, water, n - 2, "water[level=0]");
        }
        // to'rtta 8x8 maydoncha: yon devori (suv oqib ketmasin) va usti
        for (int x = 1; x < n - 1; x++) for (int z = 1; z < n - 1; z++) {
            boolean canal = x == c || x == c + 1 || z == c || z == c + 1;
            if (canal) continue;
            f.put(x, top, z, b);
            if (x == c - 1 || x == c + 2 || z == c - 1 || z == c + 2) f.put(x, water, z, b);
        }
        // tashqi devor va usti: tomning ustida mob paydo bo'lmasligi uchun yarim blok
        for (int i = 0; i < n; i++) for (int y = fl; y < water + 5; y++) {
            boolean canal = i >= c - 1 && i <= c + 2;
            if (y < top && !canal) continue;
            f.put(i, y, 0, b);
            f.put(i, y, n - 1, b);
            f.put(0, y, i, b);
            f.put(n - 1, y, i, b);
        }
        f.fill(0, water + 5, 0, n - 1, water + 5, n - 1, "cobblestone_slab[type=bottom,waterlogged=false]");
        return f;
    }
}
