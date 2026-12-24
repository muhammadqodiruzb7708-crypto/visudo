package dev.visudo.client.mixin;

import dev.visudo.core.TickRate;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Serverdan kelgan vaqt paketini faqat o'qiydi: TPS shundan o'lchanadi. */
@Mixin(ClientPacketListener.class)
abstract class TimePacketMixin {
    @Inject(method = "handleSetTime", at = @At("TAIL"))
    private void visudo$time(ClientboundSetTimePacket packet, CallbackInfo ci) {
        TickRate.shared().sample(packet.gameTime(), System.nanoTime());
    }
}
