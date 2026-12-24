package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * During a fall, looks down, puts a boat (from anywhere in the inventory) on the ground and gets in, which takes the
 * fall damage away. For your own world or server.
 */
public final class BoatClutchModule extends Module {
    private final HotbarFetch fetch = new HotbarFetch();
    private int mounting; // ticks left to get into the boat just placed

    public BoatClutchModule() {
        super("boat-clutch", "Yiqilayotganda qayiq qo'yib, unga o'tiradi.", Category.PLAYER);
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null || mc.screen != null) return;
        if (p.getY() > 90 && p.getY() < 115 && p.getX() > 36 && p.getX() < 45) { // temporary trace for the game test
            org.slf4j.LoggerFactory.getLogger("visudo").info("CLUTCH y={} vy={} fall={} ground={} riding={} hp={} mounting={}",
                p.getY(), p.getDeltaMovement().y, p.fallDistance, p.onGround(), p.isPassenger(), p.getHealth(), mounting);
        }
        if (mounting > 0) {
            mounting--;
            if (!p.isPassenger()) mount(mc, p);
            if (p.isPassenger()) mounting = 0;
            return;
        }
        if (p.onGround() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying() || p.fallDistance < 4) {
            fetch.restore(mc);
            return;
        }
        boolean near = false;
        for (int i = 1; i <= 4; i++) {
            if (!p.level().getBlockState(p.blockPosition().below(i)).isAir()) near = true;
        }
        if (!near || !fetch.take(mc, BoatClutchModule::isBoat)) return;
        p.setXRot(90);
        InteractionResult r = mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        org.slf4j.LoggerFactory.getLogger("visudo").info("CLUTCH use y={} result={}", p.getY(), r);
        if (r instanceof InteractionResult.Success) mounting = 10;
    }

    private static void mount(Minecraft mc, LocalPlayer p) {
        for (Entity e : mc.level.entitiesForRendering()) {
            String id = e.getType().getDescriptionId();
            if ((id.endsWith("boat") || id.endsWith("raft")) && p.distanceTo(e) <= 4) {
                org.slf4j.LoggerFactory.getLogger("visudo").info("CLUTCH mount boatY={} y={}", e.getY(), p.getY());
                mc.gameMode.interact(p, e, InteractionHand.MAIN_HAND);
                return;
            }
        }
    }

    private static boolean isBoat(ItemStack s) {
        String id = Inv.path(s);
        return id.endsWith("_boat") || id.endsWith("_raft");
    }

    @Override
    protected void onDisable() {
        mounting = 0;
        fetch.restore(Minecraft.getInstance());
    }
}
