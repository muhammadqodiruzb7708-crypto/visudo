package dev.visudo.core.art;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.visudo.core.schem.Schematic;
import java.util.List;
import org.junit.jupiter.api.Test;

class PixelArtTest {
    @Test
    void everyPaletteColourMapsToItself() {
        for (int i = 0; i < PixelArt.size(); i++) {
            int rgb = PixelArt.rgb(i);
            assertEquals(i, PixelArt.nearest(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255), "index " + i);
        }
    }

    @Test
    void nearestPicksTheClosestRealColour() {
        assertEquals("minecraft:red_concrete", PixelArt.block(PixelArt.nearest(150, 30, 30)));
        assertEquals("minecraft:white_concrete", PixelArt.block(PixelArt.nearest(250, 250, 250)));
    }

    @Test
    void transparentPixelsAreSkipped() {
        int[] argb = {0xFFFFFFFF, 0x00000000, 0x80000000, 0xFF000000};
        List<Schematic.Cell> cells = PixelArt.cells(argb, 2, 2, 32);
        assertEquals(3, cells.size(), "alpha 0 is skipped, alpha 128 is kept");
    }

    @Test
    void gridOfAMegapixelPicture() {
        assertEquals(120, PixelArt.grid(1080, 1080, 128)[0]);
        assertEquals(1080, PixelArt.grid(1080, 1080, 1080)[1]);
    }

    @Test
    void partsCoverThePictureWithoutOverlap() {
        int[] argb = new int[64];
        java.util.Arrays.fill(argb, 0xFF000000);
        List<Schematic.Cell> all = PixelArt.cells(argb, 8, 8, 8);
        assertEquals(64, all.size());
        int total = 0;
        for (int part = 0; part < 4; part++) {
            List<Schematic.Cell> p = PixelArt.part(all, 4, 2, part);
            assertEquals(16, p.size());
            for (Schematic.Cell c : p) {
                assertTrue(c.x() >= 0 && c.x() < 4 && c.z() >= 0 && c.z() < 4, c.toString());
            }
            total += p.size();
        }
        assertEquals(64, total);
        assertEquals(64, PixelArt.part(all, 0, 1, 0).size(), "tile 0 is the whole picture");
    }

    @Test
    void bigImagesAreShrunkToTheLimit() {
        int[] argb = new int[64];
        java.util.Arrays.fill(argb, 0xFF000000);
        List<Schematic.Cell> cells = PixelArt.cells(argb, 8, 8, 4);
        assertEquals(16, cells.size());
        for (Schematic.Cell c : cells) {
            assertTrue(c.x() < 4 && c.z() < 4 && c.y() == 0, c.toString());
            assertEquals("minecraft:black_concrete", c.state());
        }
    }
}
