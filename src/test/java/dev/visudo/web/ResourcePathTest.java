package dev.visudo.web;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ResourcePathTest {
    @Test
    public void allowsBlockFilesOnly() {
        assertTrue(ArmyApi.resourcePathOk("assets/minecraft/blockstates/grass_block.json"));
        assertTrue(ArmyApi.resourcePathOk("assets/minecraft/models/block/cube_all.json"));
        assertTrue(ArmyApi.resourcePathOk("assets/minecraft/textures/block/stone.png"));
        assertTrue(ArmyApi.resourcePathOk("assets/some_pack/textures/block/deep/a_b-c.png"));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/textures/entity/zombie/zombie.png"));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/lang/en_us.json"));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/textures/block/stone.txt"));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/textures/block/../../../x.png"));
        assertFalse(ArmyApi.resourcePathOk("../assets/minecraft/textures/block/stone.png"));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/textures/block/Stone.png"));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/textures/block/a b.png"));
        assertFalse(ArmyApi.resourcePathOk(""));
        assertFalse(ArmyApi.resourcePathOk(null));
        assertFalse(ArmyApi.resourcePathOk("assets/minecraft/textures/block/" + "a".repeat(250) + ".png"));
    }
}
