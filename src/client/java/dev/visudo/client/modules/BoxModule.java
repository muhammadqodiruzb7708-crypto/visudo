package dev.visudo.client.modules;

import java.util.List;
import net.minecraft.core.BlockPos;

/** Dunyoda ramka ko'rsatadigan modul. Ramkalarni {@code gui/WorldBoxes} chizadi. */
public interface BoxModule {
    /** Ikki burchak (ikkalasi ham ichida) va rang; {@code front} - old tomoni belgilanadigan yon (0 janub, 1 g'arb, 2 shimol, 3 sharq) yoki -1. */
    record Frame(BlockPos a, BlockPos b, int color, int front) {
    }

    List<Frame> frames();
}
