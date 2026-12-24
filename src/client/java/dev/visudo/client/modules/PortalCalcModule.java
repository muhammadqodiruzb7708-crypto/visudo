package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

/** Shows the matching portal coordinates in the other dimension. */
public final class PortalCalcModule extends Module {
    private int wait;

    public PortalCalcModule() {
        super("portal-calc", "Nether va Overworld portal koordinatasini hisoblaydi.", Category.WORLD);
    }

    @Override
    protected void onTick() {
        LocalPlayer p = Minecraft.getInstance().player;
        if (wait-- > 0 || p == null) return;
        wait = 10;
        String text;
        if (p.level().dimension() == Level.OVERWORLD) {
            text = "Nether: " + Math.floorDiv(p.getBlockX(), 8) + " " + Math.floorDiv(p.getBlockZ(), 8);
        } else if (p.level().dimension() == Level.NETHER) {
            text = "Overworld: " + p.getBlockX() * 8 + " " + p.getBlockZ() * 8;
        } else {
            return;
        }
        p.displayClientMessage(Component.literal(text), true);
    }
}
