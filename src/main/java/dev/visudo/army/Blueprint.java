package dev.visudo.army;

import dev.visudo.core.Schematic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/** Dunyodagi aniq joyga qo'yilgan chizma: qaysi katakda qaysi blok holati turishi kerak. O'zgarmaydi. */
public final class Blueprint {
    public record Cell(int x, int y, int z, String state) {
    }

    public final String name;
    public final Box box;
    private final List<Cell> cells;
    private final Map<Long, String> at = new HashMap<>();

    /** {@code cells} qurish tartibida (pastdan yuqoriga) bo'lishi kerak. */
    public Blueprint(String name, Box box, List<Cell> cells) {
        this.name = name;
        this.box = box;
        this.cells = List.copyOf(cells);
        for (Cell c : cells) {
            if (!box.contains(c.x, c.y, c.z)) throw new IllegalArgumentException("chizma katagi maydondan tashqarida");
            at.put(key(c.x, c.y, c.z), c.state);
        }
    }

    /**
     * Sxemani burchagi (x, y, z) bo'ladigan qilib joylaydi va soat mili bo'yicha {@code turns} marta 90 gradusga buradi.
     * {@code state} har holatni yangisiga almashtiradi (burilgan, tuzatilgan); null qaytarsa, blok chizmaga kirmaydi.
     */
    public static Blueprint of(String name, Schematic s, int x, int y, int z, int turns, UnaryOperator<String> state) {
        List<Cell> out = new ArrayList<>();
        for (Schematic.Block b : s.buildOrder()) {
            String st = state.apply(b.state());
            if (st == null) continue;
            int[] at = turn(b.x(), b.z(), s.width, s.length, turns);
            out.add(new Cell(x + at[0], y + b.y(), z + at[1], st));
        }
        boolean side = (turns & 1) != 0;
        int w = side ? s.length : s.width, l = side ? s.width : s.length;
        return new Blueprint(name, new Box(x, y, z, x + w - 1, y + s.height - 1, z + l - 1), out);
    }

    /** Shu chizma, ostiga qo'shimcha kataklar (poydevor) qo'yilgan holda. Kataklar chizma tagidan pastda, pastdan yuqoriga tartibda bo'ladi. */
    public Blueprint onBase(List<Cell> base) {
        int bottom = box.y1();
        for (Cell c : base) bottom = Math.min(bottom, c.y);
        List<Cell> all = new ArrayList<>(base);
        all.addAll(cells);
        return new Blueprint(name, new Box(box.x1(), bottom, box.z1(), box.x2(), box.y2(), box.z2()), all);
    }

    /** w x l maydondagi (x, z) katak soat mili bo'yicha {@code turns} marta burilgach qayerga tushadi. */
    public static int[] turn(int x, int z, int w, int l, int turns) {
        return switch (turns & 3) {
            case 1 -> new int[] {l - 1 - z, x};
            case 2 -> new int[] {w - 1 - x, l - 1 - z};
            case 3 -> new int[] {z, w - 1 - x};
            default -> new int[] {x, z};
        };
    }

    /** Suv, lava yoki suv to'ldirilgan blok: bunday kataklar hammasi qurib bo'lingach to'ldiriladi. */
    public static boolean wet(String state) {
        return state.startsWith("minecraft:water[") || state.equals("minecraft:water") || state.startsWith("minecraft:lava[")
            || state.equals("minecraft:lava") || state.contains("waterlogged=true");
    }

    public boolean hasWet() {
        for (Cell c : cells) if (wet(c.state)) return true;
        return false;
    }

    private long key(int x, int y, int z) {
        return ((long) (y - box.y1()) * box.sizeZ() + (z - box.z1())) * box.sizeX() + (x - box.x1());
    }

    public List<Cell> cells() {
        return cells;
    }

    /** Shu qismga tushgan kataklar, qurish tartibida. */
    public List<Cell> in(Box part) {
        List<Cell> out = new ArrayList<>();
        for (Cell c : cells) if (part.contains(c.x, c.y, c.z)) out.add(c);
        return out;
    }

    /** Shu katakda turishi kerak bo'lgan holat; chizmada bo'sh yoki chizmadan tashqarida bo'lsa null. */
    public String at(int x, int y, int z) {
        return box.contains(x, y, z) ? at.get(key(x, y, z)) : null;
    }
}
