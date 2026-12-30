package dev.visudo.client;

import java.util.Set;
import net.minecraft.world.level.block.Block;

/** What the X-ray lets through to the screen. Read by the block mesher threads, so it is swapped as a whole. */
public final class XrayFilter {
    /** Null: X-ray is off and every block is drawn as usual. */
    public static volatile Set<Block> visible;

    private XrayFilter() {
    }
}
