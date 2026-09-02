package com.example.mawalife.event;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.WanderingSwordsmanEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * ワールドの「物音」を放浪剣士へ伝えるイベントハンドラ
 *
 * S.T.A.L.K.E.R. のNPCが銃声や足音に反応するのと同じ発想で、
 * ブロック破壊・爆発・矢の着弾・近くの悲鳴を「音源 + 届く半径」として拾い、
 * 半径内の放浪剣士を警戒状態にする。
 * （足音そのものは WanderingSwordsmanEntity 側が毎tick直接聞いている）
 */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID)
public final class NoiseEventHandler {

    private NoiseEventHandler() {}

    /** ブロックを壊す音（採掘中のプレイヤーに気づく） */
    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        broadcastNoise(level, Vec3.atCenterOf(event.getPos()), 14.0, false);
    }

    /** 爆発音（遠くまで届く緊急の音） */
    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        if (event.getLevel().isClientSide()) return;
        broadcastNoise(event.getLevel(), event.getExplosion().getPosition(), 48.0, true);
    }

    /** 矢などの着弾音 */
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Level level = event.getProjectile().level();
        if (level.isClientSide()) return;
        broadcastNoise(level, event.getProjectile().position(), 10.0, false);
    }

    /** 近くの戦闘音・悲鳴（誰かが殴られた） */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        Level level = event.getEntity().level();
        if (level.isClientSide()) return;
        // 剣士自身が受けたダメージは entity.hurt() 側で処理済み
        if (event.getEntity() instanceof WanderingSwordsmanEntity) return;
        boolean loud = event.getAmount() >= 6.0f || event.getEntity() instanceof Player;
        broadcastNoise(level, event.getEntity().position(), loud ? 18.0 : 10.0, false);
    }

    private static void broadcastNoise(Level level, Vec3 pos, double radius, boolean urgent) {
        AABB box = new AABB(BlockPos.containing(pos)).inflate(radius);
        for (WanderingSwordsmanEntity swordsman :
                level.getEntitiesOfClass(WanderingSwordsmanEntity.class, box)) {
            if (swordsman.position().distanceToSqr(pos) <= radius * radius) {
                swordsman.hearNoise(pos, urgent);
            }
        }
    }
}
