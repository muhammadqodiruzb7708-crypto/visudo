package dev.visudo.client.army;

import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;

/**
 * The "network cable" of a bot. A bot lives inside the game's own process, so nothing is ever sent anywhere: every
 * packet the server would send to it is dropped, and there is nobody on the other end to disconnect.
 */
final class FakeConnection extends Connection {
    FakeConnection(PacketFlow flow) {
        super(flow);
        // An open (but unconnected) channel makes isConnected() true, so teleports and the like treat the bot as online.
        this.channel = new EmbeddedChannel();
    }

    @Override
    public void setReadOnly() {
    }

    @Override
    public void handleDisconnection() {
    }

    @Override
    public void setListenerForServerboundHandshake(PacketListener listener) {
    }

    @Override
    public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> info, T listener) {
    }

    @Override
    public void send(Packet<?> packet) {
    }

    @Override
    public void send(Packet<?> packet, ChannelFutureListener listener) {
    }

    @Override
    public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
    }

    @Override
    public void flushChannel() {
    }
}
