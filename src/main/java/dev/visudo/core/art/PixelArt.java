package dev.visudo.core.art;

import dev.visudo.core.schem.Schematic;
import java.util.ArrayList;
import java.util.List;

/**
 * Rasmni yer gilamiga aylantiradi: har piksel — eng yaqin rangli concrete blok. Piksel (ustun, qator) yer sathida
 * (y = 0) x = ustun, z = qator bo'lib joylashadi. Minecraft importisiz.
 * Ranglar taxminiy: o'yindagi concrete ranglaridan olingan, rangni {@link #RGB} da o'zgartirish mumkin.
 */
public final class PixelArt {
    private static final String[] NAMES = {
        "white_concrete", "orange_concrete", "magenta_concrete", "light_blue_concrete", "yellow_concrete", "lime_concrete",
        "pink_concrete", "gray_concrete", "light_gray_concrete", "cyan_concrete", "purple_concrete", "blue_concrete",
        "brown_concrete", "green_concrete", "red_concrete", "black_concrete"
    };
    private static final int[] RGB = {
        0xCFD5D6, 0xE06100, 0xA9309F, 0x2489C7, 0xF0AF15, 0x5EA918,
        0xD5658E, 0x36393D, 0x7D7D73, 0x157788, 0x64209C, 0x2D2F8F,
        0x603C1F, 0x495B24, 0x8E2121, 0x080A0F
    };

    private PixelArt() {
    }

    public static int size() {
        return NAMES.length;
    }

    /** Palitra rangi (0xRRGGBB). */
    public static int rgb(int index) {
        return RGB[index];
    }

    /** Blok nomi (minecraft: siz), palitra indeksi bo'yicha. */
    public static String block(int index) {
        return "minecraft:" + NAMES[index];
    }

    /** Eng yaqin palitra indeksi (kvadrat masofa). */
    public static int nearest(int r, int g, int b) {
        int best = 0;
        long bestD = Long.MAX_VALUE;
        for (int i = 0; i < RGB.length; i++) {
            int pr = RGB[i] >> 16 & 255, pg = RGB[i] >> 8 & 255, pb = RGB[i] & 255;
            long d = (long) (r - pr) * (r - pr) + (long) (g - pg) * (g - pg) + (long) (b - pb) * (b - pb);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    /** Kichraytirilgan rasm o'lchami {@code [gw, gh]} (blok), {@link #cells} bilan bir xil qadamda. */
    public static int[] grid(int w, int h, int maxSide) {
        int step = Math.max(1, (int) Math.ceil(Math.max(w, h) / (double) Math.max(1, maxSide)));
        return new int[] {(w + step - 1) / step, (h + step - 1) / step};
    }

    /**
     * {@code tile} blokli kvadratlarning {@code part}-chi qismi (qatorlar bo'yicha, {@code nx} ta ustunda). Koordinatalar
     * qism ichida 0 dan boshlanadi. {@code tile <= 0} bo'lsa hammasi qaytadi.
     */
    public static List<Schematic.Cell> part(List<Schematic.Cell> all, int tile, int nx, int part) {
        if (tile <= 0) return all;
        int px = part % nx, pz = part / nx;
        int x0 = px * tile, z0 = pz * tile;
        List<Schematic.Cell> out = new ArrayList<>();
        for (Schematic.Cell c : all) {
            if (c.x() >= x0 && c.x() < x0 + tile && c.z() >= z0 && c.z() < z0 + tile) {
                out.add(new Schematic.Cell(c.x() - x0, c.y(), c.z() - z0, c.state()));
            }
        }
        return out;
    }

    /**
     * Rasm pikselari (argb, qator-qator, {@code w × h}) dan yer gilami hujayralari. Shaffof (alfa &lt; 128) piksel
     * qo'yilmaydi. {@code maxSide} dan katta rasm eng yaqin piksel bilan kichraytiriladi.
     */
    public static List<Schematic.Cell> cells(int[] argb, int w, int h, int maxSide) {
        int step = Math.max(1, (int) Math.ceil(Math.max(w, h) / (double) Math.max(1, maxSide)));
        List<Schematic.Cell> out = new ArrayList<>();
        for (int row = 0; row < h; row += step) {
            for (int col = 0; col < w; col += step) {
                int p = argb[row * w + col];
                if ((p >>> 24) < 128) continue;
                int i = nearest(p >> 16 & 255, p >> 8 & 255, p & 255);
                out.add(new Schematic.Cell(col / step, 0, row / step, block(i)));
            }
        }
        return out;
    }
}
