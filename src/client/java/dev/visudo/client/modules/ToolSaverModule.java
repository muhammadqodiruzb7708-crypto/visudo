package dev.visudo.client.modules;

import dev.visudo.client.Chat;
import dev.visudo.core.Category;
import dev.visudo.core.IntSetting;
import dev.visudo.core.Module;
import dev.visudo.core.ToolWear;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;

/** When the tool you are working with is about to break, takes it out of your hand before it is lost. */
public final class ToolSaverModule extends Module {
    private final IntSetting uses = add(new IntSetting("uses", "Asbobda shuncha yoki kamroq ishlatish qolganda qo'ldan oladi.", 10, 1, 100));
    private int saved;

    public ToolSaverModule() {
        super("tool-saver", "Sinay deb turgan asbobni qo'ldan olib, sinishdan saqlaydi.", Category.PLAYER);
    }

    public int saved() {
        return saved;
    }

    @Override
    protected void onEnable() {
        saved = 0;
    }

    private static int usesLeft(ItemStack s) {
        if (s.isEmpty()) return ToolWear.EMPTY;
        return s.isDamageableItem() ? s.getMaxDamage() - s.getDamageValue() : ToolWear.NO_WEAR;
    }

    @Override
    protected void onTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null || mc.gameMode == null || mc.screen != null) return;
        boolean working = mc.options.keyAttack.isDown() || mc.options.keyUse.isDown() || mc.gameMode.isDestroying();
        if (!working || !ToolWear.low(usesLeft(p.getMainHandItem()), uses.get())) return;
        int[] hotbar = new int[9];
        for (int i = 0; i < 9; i++) hotbar[i] = usesLeft(p.getInventory().getItem(i));
        String name = p.getMainHandItem().getHoverName().getString();
        int left = usesLeft(p.getMainHandItem());
        int slot = ToolWear.safeSlot(hotbar, uses.get());
        mc.gameMode.stopDestroyBlock();
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
        if (slot >= 0) p.getInventory().setSelectedSlot(slot);
        saved++;
        Chat.info(name + " sinay deb turibdi (" + left + " marta qoldi), "
            + (slot >= 0 ? "qo'ldan olindi." : "ishni to'xtatdim: hotbar'da almashtirishga joy yo'q."));
    }
}
