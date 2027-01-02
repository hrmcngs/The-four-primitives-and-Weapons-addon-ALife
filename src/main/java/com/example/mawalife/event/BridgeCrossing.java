package com.example.mawalife.event;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.BridgeBladeEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 橋の剣を右クリックで掴んでいる間の処理。向こう岸か別の剣に狙いを合わせてボタンを離すと、剣が砕けて瞬間移動する。
 * 狙いはサーバーが視線から求め、クライアントからはボタンを離したことだけが届く。
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID)
public final class BridgeCrossing {

    /** 掴んだ剣を見たまま、これより早く離したら移動しない ( tick )。剣をクリックしただけで、その奥へ飛ばないようにする */
    private static final int SHORTEST_HOLD = 4;
    /** ボタンを離してから移動するまで ( tick )。剣が歪んで砕けるところまで、本人に見せる */
    public static final int SHATTER = BridgeBladeEntity.GATHER_TIME + 3;
    /** 狙いがこれより動いたら、別の行き先とみなす */
    private static final double SAME_TARGET = 6;
    /** 狙っている間、行き先に光を立てる間隔 ( tick ) */
    private static final int LIGHT_INTERVAL = 10;

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();
    private static final Map<UUID, Departure> DEPARTURES = new HashMap<>();

    private static final class Hold {
        final BridgeBladeEntity blade;
        Vec3 target;
        int ticks;

        Hold(BridgeBladeEntity blade) {
            this.blade = blade;
        }

        boolean isBroken(ServerPlayer player) {
            // 掴んだあとは、剣から歩いて離れてもよい。
            return !player.isAlive() || player.isPassenger() || !blade.isWhole() || player.level() != blade.level()
                    || player.distanceToSqr(blade) > BridgeBladeEntity.AIM_RANGE * BridgeBladeEntity.AIM_RANGE;
        }
    }

    /** 剣が砕け、移動を待っている人 */
    private static final class Departure {
        final ServerLevel level;
        final Vec3 target;
        int ticks = SHATTER;

        Departure(ServerLevel level, Vec3 target) {
            this.level = level;
            this.target = target;
        }
    }

    private BridgeCrossing() {}

    public static void grab(ServerPlayer player, BridgeBladeEntity blade) {
        if (!player.isAlive() || player.isPassenger() || player.isSpectator() || !blade.isWhole() || DEPARTURES.containsKey(player.getUUID())) return;
        // カーソルが合っているかは押した本人の画面で決まる。ここでは、通信の遅れを見込んだ距離だけを確かめる。
        if (player.distanceToSqr(blade) > Mth.square(BridgeBladeEntity.REACH + 2)) return;
        HOLDS.put(player.getUUID(), new Hold(blade));
        player.displayClientMessage(Component.translatable("message.maw_alife_addon.bridge_blade.aim"), true);
        player.level().playSound(null, blade.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1, 1.2F);
    }

    /** ボタンを離した。狙いが合っていれば移動する。cancelled は、画面を開くなどして離れたとき */
    public static void release(ServerPlayer player, boolean cancelled) {
        Hold hold = HOLDS.remove(player.getUUID());
        if (hold == null || cancelled || hold.isBroken(player)) return;
        if (hold.ticks < SHORTEST_HOLD && BridgeBladeEntity.match(player.getEyePosition(), player.getLookAngle(), hold.blade.position()) > BridgeBladeEntity.AIM) return;
        Vec3 target = hold.blade.aim(player);
        if (target == null) return;
        DEPARTURES.put(player.getUUID(), new Departure(player.serverLevel(), target));
        hold.blade.shatter();
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        Hold hold = HOLDS.get(player.getUUID());
        if (hold == null) return;
        if (hold.isBroken(player)) {
            HOLDS.remove(player.getUUID());
            return;
        }
        hold.ticks++;
        Vec3 target = hold.blade.aim(player);
        boolean same = target != null && hold.target != null && target.distanceTo(hold.target) < SAME_TARGET;
        hold.target = target;
        if (target == null) return;
        // 狙いが合ったことを音で知らせる。
        if (!same) player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.6F);
        if (!same || hold.ticks % LIGHT_INTERVAL == 0) {
            // 行き先の剣の長さに沿って光らせる。
            player.serverLevel().sendParticles(player, ParticleTypes.END_ROD, true, target.x, target.y + BridgeBladeEntity.hover(0), target.z, 8, 0.12, 0.5, 0.12, 0.01);
        }
    }

    /** プレイヤー自身の更新中に動かすと元の位置へ戻されるので、移動は全体の更新が済んでから行う */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || DEPARTURES.isEmpty()) return;
        for (UUID id : List.copyOf(DEPARTURES.keySet())) {
            Departure departure = DEPARTURES.get(id);
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive() || player.level() != departure.level) {
                DEPARTURES.remove(id);
            } else if (--departure.ticks <= 0) {
                DEPARTURES.remove(id);
                arrive(player, departure);
            }
        }
    }

    private static void arrive(ServerPlayer player, Departure departure) {
        Vec3 to = departure.target;
        player.stopRiding();
        // 向きは送らず、移動の間もなめらかに見回せるようにする。
        player.connection.teleport(to.x, to.y, to.z, player.getYRot(), player.getXRot(), RelativeMovement.ROTATION);
        // 移動した距離を、歩いて速く動きすぎたものと数えさせない。
        player.connection.resetPosition();
        player.resetFallDistance();
        // 着いた所の剣の真ん中から、外へ輪を描いて散らす。
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * 2 * i / 12;
            departure.level.sendParticles(ParticleTypes.END_ROD, to.x + Math.cos(angle) * 0.5, to.y + BridgeBladeEntity.hover(0), to.z + Math.sin(angle) * 0.5,
                    0, Math.cos(angle), 0, Math.sin(angle), 0.12);
        }
        playShatter(departure.level, BlockPos.containing(to));
    }

    public static void playShatter(ServerLevel level, BlockPos at) {
        level.playSound(null, at, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 1.4F);
        level.playSound(null, at, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1, 1.1F);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        HOLDS.remove(event.getEntity().getUUID());
        DEPARTURES.remove(event.getEntity().getUUID());
    }
}
