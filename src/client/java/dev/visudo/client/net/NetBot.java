package dev.visudo.client.net;

import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.client.ClientBrandRetriever;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.HashedStack;
import net.minecraft.network.PacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ClientboundCodeOfConductPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.configuration.ServerboundAcceptCodeOfConductPacket;
import net.minecraft.network.protocol.configuration.ServerboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ServerboundSelectKnownPacks;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.CommonPlayerSpawnInfo;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundHelloPacket;
import net.minecraft.network.protocol.login.ClientboundLoginCompressionPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundLoginAcknowledgedPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.EventLoopGroupHolder;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Serverga offline akkaunt bilan oddiy o'yinchidek ulangan bot: serverda mod kerak emas. Faqat oddiy o'yin yuboradigan
 * paketlarni yuboradi. Paketlar tarmoq oqimida o'qiladi, o'yin holati esa klient tickida yangilanadi.
 */
final class NetBot {
    enum Phase { CONNECTING, PLAYING, CLOSED }

    /** Bot ko'rib turgan jonzot yoki narsa. */
    static final class Seen {
        final int id;
        final EntityType<?> type;
        final UUID uuid;
        double x, y, z;
        // siljish paketlari shu nuqtaga nisbatan keladi
        private double bx, by, bz;

        Seen(int id, EntityType<?> type, UUID uuid, double x, double y, double z) {
            this.id = id;
            this.type = type;
            this.uuid = uuid;
            put(x, y, z);
        }

        void put(double x, double y, double z) {
            this.x = bx = x;
            this.y = by = y;
            this.z = bz = z;
        }

        double dist(NetBody b) {
            return Math.sqrt((x - b.x) * (x - b.x) + (y - b.y) * (y - b.y) + (z - b.z) * (z - b.z));
        }
    }

    final String name;
    final UUID uuid;
    final NetBody body = new NetBody();
    final Map<Integer, Seen> seen = new HashMap<>();
    /** O'yinchi inventari oynasidagi tartibda: 5-8 zirh, 9-35 sumka, 36-44 tezkor, 45 chap qo'l. */
    final ItemStack[] bag = new ItemStack[46];
    private final InetSocketAddress address;
    private final String host;
    private final RegistryAccess registries;
    private final ConcurrentLinkedQueue<Packet<?>> inbox = new ConcurrentLinkedQueue<>();
    private Connection net;
    volatile Phase phase = Phase.CONNECTING;
    volatile String why = "";
    NetWorld world;
    ResourceKey<Level> dimension;
    int entityId = -1, food = 20, held, stateId, sequence, ticks;
    float health = 20;
    private boolean loaded, wasSprinting, placed;
    private Input lastInput = Input.EMPTY;
    private double sentX, sentY, sentZ;
    private float sentYaw, sentPitch;
    private boolean sentGround;
    private int sincePos;

    NetBot(String name, InetSocketAddress address, String host, RegistryAccess registries) {
        this.name = name;
        this.uuid = UUIDUtil.createOfflinePlayerUUID(name);
        this.address = address;
        this.host = host;
        this.registries = registries;
        java.util.Arrays.fill(bag, ItemStack.EMPTY);
    }

    // ---- ulanish ----

    /** Ulanishni boshlaydi; natija {@link #phase} da ko'rinadi. O'yin oqimini to'xtatmaydi. */
    void connect() {
        net = new Connection(PacketFlow.CLIENTBOUND);
        Connection.connect(address, EventLoopGroupHolder.remote(false), net).addListener(f -> {
            if (!f.isSuccess()) {
                close("ulanib bo'lmadi");
                return;
            }
            try {
                net.initiateServerboundPlayConnection(host, address.getPort(), listener(ClientLoginPacketListener.class));
                net.send(new ServerboundHelloPacket(name, uuid));
            } catch (RuntimeException e) {
                close(String.valueOf(e.getMessage()));
            }
        });
    }

    void leave(String reason) {
        if (phase == Phase.CLOSED) return;
        close(reason);
        if (net != null && net.isConnected()) net.disconnect(Component.literal(reason));
    }

    private void close(String reason) {
        if (phase == Phase.CLOSED) return;
        why = reason;
        phase = Phase.CLOSED;
    }

    @SuppressWarnings("unchecked")
    private <T extends PacketListener> T listener(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    default -> type.getSimpleName() + " " + name;
                };
            }
            if (args != null && args.length == 1 && method.getReturnType() == void.class) {
                if (args[0] instanceof Packet<?> p) {
                    receive(p);
                    return null;
                }
                if (args[0] instanceof DisconnectionDetails d) {
                    close(d.reason().getString());
                    return null;
                }
            }
            if (method.isDefault()) return InvocationHandler.invokeDefault(self, method, args);
            return method.getReturnType() == boolean.class ? net.isConnected() : null;
        });
    }

    /** Tarmoq oqimi: kirish va sozlash bosqichi shu yerda javoblanadi, o'yin paketlari navbatga tushadi. */
    private void receive(Packet<?> packet) {
        switch (packet) {
            case ClientboundHelloPacket p -> {
                close("server litsenziyali akkaunt talab qiladi (online-mode yoqilgan)");
                net.disconnect(Component.literal("offline"));
            }
            case ClientboundLoginDisconnectPacket p -> close(p.reason().getString());
            case ClientboundLoginCompressionPacket p -> net.setupCompression(p.getCompressionThreshold(), false);
            case ClientboundCustomQueryPacket p -> net.send(new ServerboundCustomQueryAnswerPacket(p.transactionId(), null));
            case ClientboundCookieRequestPacket p -> net.send(new ServerboundCookieResponsePacket(p.key(), null));
            case ClientboundLoginFinishedPacket p -> {
                net.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, listener(ClientConfigurationPacketListener.class));
                net.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
                net.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
                hello();
            }
            case ClientboundSelectKnownPacks p -> net.send(new ServerboundSelectKnownPacks(p.knownPacks())); // reyestr egasinikidan olinadi
            case ClientboundCodeOfConductPacket p -> net.send(ServerboundAcceptCodeOfConductPacket.INSTANCE); // egasi shu serverga kirishda rozi bo'lgan
            case ClientboundFinishConfigurationPacket p -> {
                net.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(registries)), listener(ClientGamePacketListener.class));
                net.send(ServerboundFinishConfigurationPacket.INSTANCE);
                net.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(registries), () -> false));
            }
            case ClientboundStartConfigurationPacket p -> {
                net.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, listener(ClientConfigurationPacketListener.class));
                net.send(ServerboundConfigurationAcknowledgedPacket.INSTANCE);
                net.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
            }
            case ClientboundKeepAlivePacket p -> net.send(new ServerboundKeepAlivePacket(p.getId()));
            case ClientboundPingPacket p -> net.send(new ServerboundPongPacket(p.getId()));
            case ClientboundResourcePackPushPacket p -> net.send(new ServerboundResourcePackPacket(p.id(), ServerboundResourcePackPacket.Action.DECLINED));
            case ClientboundDisconnectPacket p -> close(p.reason().getString());
            case ClientboundBundlePacket p -> p.subPackets().forEach(this::receive);
            default -> inbox.add(packet);
        }
    }

    private void hello() {
        net.send(new ServerboundCustomPayloadPacket(new BrandPayload(ClientBrandRetriever.getClientModName())));
        ClientInformation d = ClientInformation.createDefault();
        net.send(new ServerboundClientInformationPacket(new ClientInformation(d.language(), 6, d.chatVisibility(), d.chatColors(), 0x7F, d.mainHand(), false, true, d.particleStatus())));
    }

    // ---- o'yin holati ----

    /** Bir tick boshida: kelgan paketlar holatga aylanadi. True - bot o'ynashga tayyor. */
    boolean begin() {
        ticks++;
        if (net != null && phase != Phase.CLOSED) {
            if (net.isConnected()) net.tick();
            else if (!net.isConnecting()) close(net.getDisconnectionDetails() == null ? "aloqa uzildi" : net.getDisconnectionDetails().reason().getString());
        }
        for (Packet<?> p; (p = inbox.poll()) != null && phase != Phase.CLOSED; ) apply(p);
        if (phase != Phase.PLAYING || !placed || world == null || !world.loaded((int) Math.floor(body.x), (int) Math.floor(body.z))) return false;
        if (!loaded) {
            loaded = true;
            net.send(new ServerboundPlayerLoadedPacket());
        }
        body.forward = 0;
        body.jump = body.sprint = false;
        return true;
    }

    private void enter(CommonPlayerSpawnInfo info) {
        DimensionType t = info.dimensionType().value();
        world = new NetWorld(registries, t.minY(), t.height());
        dimension = info.dimension();
        seen.clear();
        loaded = placed = false;
        body.vx = body.vy = body.vz = 0;
    }

    private void apply(Packet<?> packet) {
        switch (packet) {
            case ClientboundLoginPacket p -> {
                entityId = p.playerId();
                enter(p.commonPlayerSpawnInfo());
                phase = Phase.PLAYING;
            }
            case ClientboundRespawnPacket p -> enter(p.commonPlayerSpawnInfo());
            case ClientboundLevelChunkWithLightPacket p -> {
                if (world != null) world.load(p.getX(), p.getZ(), p.getChunkData());
            }
            case ClientboundForgetLevelChunkPacket p -> {
                if (world != null) world.forget(p.pos());
            }
            case ClientboundChunkBatchFinishedPacket p -> net.send(new ServerboundChunkBatchReceivedPacket(5.0f));
            case ClientboundBlockUpdatePacket p -> {
                if (world != null) world.set(p.getPos(), p.getBlockState());
            }
            case ClientboundSectionBlocksUpdatePacket p -> {
                if (world != null) p.runUpdates((pos, st) -> world.set(pos, st));
            }
            case ClientboundPlayerPositionPacket p -> {
                PositionMoveRotation to = PositionMoveRotation.calculateAbsolute(
                    new PositionMoveRotation(body.pos(), new Vec3(body.vx, body.vy, body.vz), body.yaw, body.pitch), p.change(), p.relatives());
                body.x = to.position().x;
                body.y = to.position().y;
                body.z = to.position().z;
                body.vx = to.deltaMovement().x;
                body.vy = to.deltaMovement().y;
                body.vz = to.deltaMovement().z;
                body.yaw = to.yRot();
                body.pitch = to.xRot();
                placed = true;
                net.send(new ServerboundAcceptTeleportationPacket(p.id()));
                net.send(new ServerboundMovePlayerPacket.PosRot(body.x, body.y, body.z, body.yaw, body.pitch, false, false));
                remember();
            }
            case ClientboundSetHealthPacket p -> {
                health = p.getHealth();
                food = p.getFood();
            }
            case ClientboundSetHeldSlotPacket p -> held = p.slot();
            case ClientboundContainerSetContentPacket p -> {
                if (p.containerId() == 0) {
                    stateId = p.stateId();
                    for (int i = 0; i < Math.min(bag.length, p.items().size()); i++) bag[i] = p.items().get(i);
                }
            }
            case ClientboundContainerSetSlotPacket p -> {
                if (p.getContainerId() == 0 && p.getSlot() >= 0 && p.getSlot() < bag.length) {
                    stateId = p.getStateId();
                    bag[p.getSlot()] = p.getItem();
                }
            }
            case ClientboundSetPlayerInventoryPacket p -> {
                int i = p.slot(), to = i < 9 ? 36 + i : i < 36 ? i : i < 40 ? 8 - (i - 36) : i == 40 ? 45 : -1;
                if (to >= 0) bag[to] = p.contents();
            }
            case ClientboundAddEntityPacket p -> seen.put(p.getId(), new Seen(p.getId(), p.getType(), p.getUUID(), p.getX(), p.getY(), p.getZ()));
            case ClientboundRemoveEntitiesPacket p -> p.getEntityIds().forEach((int id) -> seen.remove(id));
            case ClientboundMoveEntityPacket p -> {
                Seen e = seen.get(p.entityId);
                if (e != null && p.hasPosition()) e.put(step(e.bx, p.getXa()), step(e.by, p.getYa()), step(e.bz, p.getZa()));
            }
            case ClientboundEntityPositionSyncPacket p -> {
                Seen e = seen.get(p.id());
                if (e != null) e.put(p.values().position().x, p.values().position().y, p.values().position().z);
            }
            case ClientboundTeleportEntityPacket p -> {
                Seen e = seen.get(p.id());
                if (e != null) {
                    Vec3 to = PositionMoveRotation.calculateAbsolute(new PositionMoveRotation(new Vec3(e.x, e.y, e.z), Vec3.ZERO, 0, 0), p.change(), p.relatives()).position();
                    e.put(to.x, to.y, to.z);
                }
            }
            case ClientboundSetEntityMotionPacket p -> {
                if (p.getId() == entityId) {
                    body.vx = p.getMovement().x;
                    body.vy = p.getMovement().y;
                    body.vz = p.getMovement().z;
                }
            }
            case ClientboundExplodePacket p -> p.playerKnockback().ifPresent(k -> {
                body.vx += k.x;
                body.vy += k.y;
                body.vz += k.z;
            });
            default -> {
                // botga kerak emas (ovoz, zarracha, chat...)
            }
        }
    }

    private static double step(double base, short delta) {
        return delta == 0 ? base : (Math.round(base * 4096) + delta) / 4096.0;
    }

    /** Tick oxirida: tana siljiydi va siljigani serverga yuboriladi. */
    void end() {
        if (phase != Phase.PLAYING || !loaded) return;
        Input in = new Input(body.forward > 0, body.forward < 0, false, false, body.jump, false, body.sprint);
        if (!in.equals(lastInput)) net.send(new ServerboundPlayerInputPacket(lastInput = in));
        boolean sprint = body.sprint && body.forward > 0 && food > 6;
        body.sprint = sprint;
        if (sprint != wasSprinting) {
            wasSprinting = sprint;
            command(sprint ? ServerboundPlayerCommandPacket.Action.START_SPRINTING : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
        }
        if (health > 0) body.tick(world);
        double dx = body.x - sentX, dy = body.y - sentY, dz = body.z - sentZ;
        boolean moved = dx * dx + dy * dy + dz * dz > 4.0e-8 || ++sincePos >= 20, turned = body.yaw != sentYaw || body.pitch != sentPitch;
        if (moved && turned) net.send(new ServerboundMovePlayerPacket.PosRot(body.x, body.y, body.z, body.yaw, body.pitch, body.onGround, body.bumped));
        else if (moved) net.send(new ServerboundMovePlayerPacket.Pos(body.x, body.y, body.z, body.onGround, body.bumped));
        else if (turned) net.send(new ServerboundMovePlayerPacket.Rot(body.yaw, body.pitch, body.onGround, body.bumped));
        else if (sentGround != body.onGround) net.send(new ServerboundMovePlayerPacket.StatusOnly(body.onGround, body.bumped));
        if (moved) remember();
        sentYaw = body.yaw;
        sentPitch = body.pitch;
        sentGround = body.onGround;
        net.send(ServerboundClientTickEndPacket.INSTANCE);
    }

    private void remember() {
        sentX = body.x;
        sentY = body.y;
        sentZ = body.z;
        sincePos = 0;
    }

    // ---- harakatlar ----

    private void command(ServerboundPlayerCommandPacket.Action a) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(entityId);
        b.writeEnum(a);
        b.writeVarInt(0);
        net.send(ServerboundPlayerCommandPacket.STREAM_CODEC.decode(b));
    }

    void respawn() {
        net.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
    }

    void swing() {
        net.send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
    }

    void attack(Seen e) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(e.id);
        b.writeVarInt(1); // zarba
        b.writeBoolean(false);
        net.send(ServerboundInteractPacket.STREAM_CODEC.decode(b));
        swing();
    }

    void dig(ServerboundPlayerActionPacket.Action a, BlockPos p, Direction side) {
        net.send(new ServerboundPlayerActionPacket(a, p, side, ++sequence));
    }

    void use() {
        net.send(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, ++sequence, body.yaw, body.pitch));
    }

    void release() {
        net.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
    }

    void useOn(BlockPos p, Direction side) {
        net.send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(p), side, p, false), ++sequence));
        swing();
    }

    void select(int slot) {
        if (slot == held) return;
        held = slot;
        net.send(new ServerboundSetCarriedItemPacket(slot));
    }

    ItemStack hand() {
        return bag[36 + held];
    }

    /** Inventar oynasidagi bosish; natijani server qaytarib yuboradi. */
    void click(int slot, int button, ClickType type) {
        net.send(new ServerboundContainerClickPacket(0, stateId, (short) slot, (byte) button, type, new Int2ObjectOpenHashMap<>(), HashedStack.EMPTY));
    }

    /** Buyumni qo'lga oladi: sumkada bo'lsa avval tezkor qatorning {@code hotbar} katagiga o'tkazadi. True - qo'lda. */
    boolean hold(int slot, int hotbar) {
        if (slot >= 36 && slot < 45) {
            select(slot - 36);
            return true;
        }
        click(slot, hotbar, ClickType.SWAP);
        ItemStack a = bag[slot]; // server javobigacha taxmin
        bag[slot] = bag[36 + hotbar];
        bag[36 + hotbar] = a;
        select(hotbar);
        return true;
    }
}
