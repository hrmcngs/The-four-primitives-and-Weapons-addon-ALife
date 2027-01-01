import com.example.mawalife.MawAlifeAddon;

import io.netty.buffer.Unpooled;

import net.minecraft.network.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.network.protocol.login.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.*;

import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 画面を持たない、通信だけのプレイヤー。本物のクライアントと同じくソケットで接続し、Forge のログイン手順を踏み、
 * 同じパケットを送る。サーバーから見ると、ほかの人が入ってきたのと区別がつかない。
 */
public final class BotPlayer {
    private static final ResourceLocation HANDSHAKE = new ResourceLocation("fml", "handshake");

    public final String name;
    private final Connection connection;
    public volatile int id = -1;
    /** クライアントとして自分がいるつもりの所。サーバーから届いたものだけで決まる */
    public volatile Vec3 position;
    public volatile float health = 20;
    public volatile Component disconnected;
    private volatile float yaw, pitch;
    /** 届いたパケット。本物のクライアントと同じく、次のティックでまとめて処理する */
    private final Queue<Object> received = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /** 砕けるところを見た剣 */
    public final Set<Integer> shattered = ConcurrentHashMap.newKeySet();
    /** ほかの人が瞬間移動した先として、最後に見えた所 */
    public final Map<Integer, Vec3> jumps = new ConcurrentHashMap<>();
    /** 見えているほかの人 */
    public final Set<Integer> others = ConcurrentHashMap.newKeySet();

    public BotPlayer(String name, int port) throws InterruptedException {
        this.name = name;
        connection = Connection.connectToServer(new InetSocketAddress("127.0.0.1", port), false);
        connection.setListener(listener(ClientLoginPacketListener.class, this::login));
        // 接続の準備と最初の送信が重なると、受信が止まることがある（JoinAgent と同じ理由）。
        Thread.sleep(100);
        connection.send(new ClientIntentionPacket("127.0.0.1", port, ConnectionProtocol.LOGIN));
        connection.send(new ServerboundHelloPacket(name, Optional.empty()));
    }

    private interface Receiver { void receive(Object packet); }

    private PacketListener listener(Class<? extends PacketListener> type, Receiver receiver) {
        return (PacketListener) Proxy.newProxyInstance(BotPlayer.class.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getName().equals("onDisconnect")) disconnected = (Component) args[0];
            else if (method.getReturnType() == boolean.class) return method.getName().equals("equals") ? proxy == args[0] : connection.isConnected();
            else if (method.getReturnType() == int.class) return System.identityHashCode(proxy);
            else if (method.getReturnType() == String.class) return name;
            else if (args != null && args.length == 1) receiver.receive(args[0]);
            return null;
        });
    }

    // ---- ログイン ----

    private void login(Object packet) {
        if (packet instanceof ClientboundLoginCompressionPacket compression) {
            connection.setupCompression(compression.getCompressionThreshold(), false);
        } else if (packet instanceof ClientboundLoginDisconnectPacket refused) {
            disconnected = refused.getReason();
        } else if (packet instanceof ClientboundCustomQueryPacket query) {
            answer(query);
        } else if (packet instanceof ClientboundGameProfilePacket) {
            connection.setProtocol(ConnectionProtocol.PLAY);
            connection.setListener(listener(ClientGamePacketListener.class, received::add));
        }
    }

    /** Forge のログイン手順。サーバーと同じ JVM なので、レジストリや設定は受け取ったことにするだけでよい */
    private void answer(ClientboundCustomQueryPacket query) {
        FriendlyByteBuf data = query.getData();
        ResourceLocation target = data.readResourceLocation();
        data.readVarInt();
        int message = data.readUnsignedByte();
        if (!target.equals(HANDSHAKE)) throw new IllegalStateException("Unexpected login message on " + target);
        if (message == 5) return; // MOD一覧。返事はいらない。
        FriendlyByteBuf body = new FriendlyByteBuf(Unpooled.buffer());
        if (message == 1) {
            body.writeByte(2);
            new HandshakeMessages.C2SModListReply().encode(body);
        } else {
            body.writeByte(99);
        }
        FriendlyByteBuf reply = new FriendlyByteBuf(Unpooled.buffer());
        reply.writeResourceLocation(HANDSHAKE);
        reply.writeVarInt(body.readableBytes());
        reply.writeBytes(body);
        connection.send(new ServerboundCustomQueryPacket(query.getTransactionId(), reply));
    }

    // ---- 受信 ----

    private void play(Object packet) {
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (var part : bundle.subPackets()) play(part);
        } else if (packet instanceof ClientboundLoginPacket login) {
            connection.send(new ServerboundClientInformationPacket("ja_jp", 8, ChatVisiblity.FULL, true, 0, HumanoidArm.RIGHT, false, true));
            id = login.playerId();
        } else if (packet instanceof ClientboundKeepAlivePacket alive) {
            connection.send(new ServerboundKeepAlivePacket(alive.getId()));
        } else if (packet instanceof ClientboundPlayerPositionPacket moved) {
            Vec3 at = position == null ? Vec3.ZERO : position;
            var relative = moved.getRelativeArguments();
            position = new Vec3(moved.getX() + (relative.contains(RelativeMovement.X) ? at.x : 0),
                    moved.getY() + (relative.contains(RelativeMovement.Y) ? at.y : 0), moved.getZ() + (relative.contains(RelativeMovement.Z) ? at.z : 0));
            yaw = moved.getYRot() + (relative.contains(RelativeMovement.Y_ROT) ? yaw : 0);
            pitch = moved.getXRot() + (relative.contains(RelativeMovement.X_ROT) ? pitch : 0);
            connection.send(new ServerboundAcceptTeleportationPacket(moved.getId()));
            connection.send(new ServerboundMovePlayerPacket.PosRot(position.x, position.y, position.z, yaw, pitch, false));
        } else if (packet instanceof ClientboundTeleportEntityPacket jumped) {
            jumps.put(jumped.getId(), new Vec3(jumped.getX(), jumped.getY(), jumped.getZ()));
        } else if (packet instanceof ClientboundEntityEventPacket event) {
            FriendlyByteBuf data = new FriendlyByteBuf(Unpooled.buffer());
            event.write(data);
            int entity = data.readInt();
            if (data.readByte() == 3) shattered.add(entity);
        } else if (packet instanceof ClientboundRemoveEntitiesPacket removed) {
            removed.getEntityIds().forEach((int entity) -> {
                others.remove(entity);
            });
        } else if (packet instanceof ClientboundAddPlayerPacket added) {
            others.add(added.getEntityId());
        } else if (packet instanceof ClientboundSetHealthPacket hurt) {
            health = hurt.getHealth();
        } else if (packet instanceof ClientboundDisconnectPacket kicked) {
            disconnected = kicked.getReason();
        }
    }

    // ---- 送信 ----

    /** 本物のクライアントと同じ間隔で呼ぶ */
    public synchronized void tick() {
        connection.tick();
        for (Object packet; (packet = received.poll()) != null;) play(packet);
        if (id < 0 || position == null || !connection.isConnected()) return;
        connection.send(new ServerboundMovePlayerPacket.PosRot(position.x, position.y, position.z, yaw, pitch, true));
    }

    public synchronized void lookAt(Vec3 target) {
        Vec3 to = target.subtract(position.add(0, 1.62, 0));
        yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        pitch = (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance()));
        tick();
    }

    /** 右クリックを押し始める */
    public void use(Entity entity) {
        connection.send(ServerboundInteractPacket.createInteractionPacket(entity, false, InteractionHand.MAIN_HAND, new Vec3(0, 1.3, 0)));
        connection.send(ServerboundInteractPacket.createInteractionPacket(entity, false, InteractionHand.MAIN_HAND));
    }

    /** 右クリックを離す。クライアントの AddonNetwork.sendRelease と同じ中身 */
    public void grab(int id) {
        FriendlyByteBuf data = new FriendlyByteBuf(Unpooled.buffer());
        data.writeByte(1);
        data.writeVarInt(id);
        sendAddon(data);
    }

    public void release() {
        release(false);
    }

    public void release(boolean cancelled) {
        FriendlyByteBuf data = new FriendlyByteBuf(Unpooled.buffer());
        data.writeByte(0);
        data.writeBoolean(cancelled);
        sendAddon(data);
    }

    private void sendAddon(FriendlyByteBuf data) {
        connection.send(new ServerboundCustomPayloadPacket(new ResourceLocation(MawAlifeAddon.MODID, "main"), data));
    }

    public void respawn() {
        connection.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
    }

    /** 電源が切れたように、断りなく切断する */
    public void drop() {
        connection.disconnect(Component.literal("bot left"));
    }
}
