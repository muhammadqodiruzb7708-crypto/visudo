package dev.visudo.client.modules;

import dev.visudo.core.Category;
import dev.visudo.core.ChoiceSetting;
import dev.visudo.core.Corners;
import dev.visudo.core.Module;
import net.minecraft.client.Minecraft;

/** Shows W A S D and space on the screen and lights them up while you press them. The drawing is done by the HUD. */
public final class KeystrokesModule extends Module {
    private final ChoiceSetting corner = add(new ChoiceSetting("corner", "Tugmalar ekranning qaysi burchagida turadi.", Corners.BOTTOM_RIGHT, Corners.ALL));

    public KeystrokesModule() {
        super("keystrokes", "Bosilayotgan W A S D va probel tugmalarini ekranda ko'rsatadi.", Category.RENDER);
    }

    public String corner() {
        return corner.get();
    }

    /** Forward, left, back, right, jump. */
    public boolean[] pressed() {
        Minecraft mc = Minecraft.getInstance();
        boolean open = mc.screen != null;
        return new boolean[] {
            !open && mc.options.keyUp.isDown(), !open && mc.options.keyLeft.isDown(), !open && mc.options.keyDown.isDown(),
            !open && mc.options.keyRight.isDown(), !open && mc.options.keyJump.isDown()
        };
    }
}
