package com.example.mawalife.network;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.BridgeBladeEntity;
import com.example.mawalife.event.BridgeCrossing;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/** アドオンの通信。橋の剣を掴んだことと、離したことを伝える */
public final class AddonNetwork {

    private static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(MawAlifeAddon.MODID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    private AddonNetwork() {}

    /** cancelled は、画面を開くなどして、狙った所へ移動せずにやめるとき */
    private record ReleaseBlade(boolean cancelled) {}

    private record GrabBlade(int id) {}

    public static void register() {
        CHANNEL.registerMessage(1, GrabBlade.class, (message, buffer) -> buffer.writeVarInt(message.id()),
                buffer -> new GrabBlade(buffer.readVarInt()), (message, context) -> {
            context.get().enqueueWork(() -> {
                ServerPlayer player = context.get().getSender();
                if (player != null && player.level().getEntity(message.id()) instanceof BridgeBladeEntity blade) BridgeCrossing.grab(player, blade);
            });
            context.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(0, ReleaseBlade.class, (message, buffer) -> buffer.writeBoolean(message.cancelled()),
                buffer -> new ReleaseBlade(buffer.readBoolean()), (message, context) -> {
            context.get().enqueueWork(() -> {
                ServerPlayer player = context.get().getSender();
                if (player != null) BridgeCrossing.release(player, message.cancelled());
            });
            context.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendGrab(int id) {
        CHANNEL.sendToServer(new GrabBlade(id));
    }

    public static void sendRelease(boolean cancelled) {
        CHANNEL.sendToServer(new ReleaseBlade(cancelled));
    }
}
