package dev.visudo.core;

/**
 * How dangerous a free spot on the ground is in the Overworld: hostile creatures appear only where the block light is 0,
 * and where the sky reaches they need the dark of night (or a storm) as well.
 */
public enum SpawnRisk {
    SAFE, NIGHT, ALWAYS;

    /** @param blockLight light from torches and other blocks, 0..15; @param skyLight how much the sky reaches, 0..15 */
    public static SpawnRisk of(int blockLight, int skyLight) {
        if (blockLight > 0) return SAFE;
        return skyLight > 0 ? NIGHT : ALWAYS;
    }
}
