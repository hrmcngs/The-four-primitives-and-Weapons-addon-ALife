package com.example.mawalife.event;

import com.example.mawalife.MawAlifeAddon;
import com.example.mawalife.entity.WanderingSwordsmanEntity;
import com.example.mawalife.entity.ai.NoiseKind;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.VanillaGameEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Converts local server events into sound stimuli for the swordsman. */
@Mod.EventBusSubscriber(modid = MawAlifeAddon.MODID)
public final class NoiseEventHandler {
    private NoiseEventHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGameEvent(VanillaGameEvent event) {
        GameEvent gameEvent = event.getVanillaEvent();
        Entity source = event.getCause();
        NoiseKind kind;
        if (gameEvent == GameEvent.STEP && (source instanceof Player || source instanceof Enemy)) {
            kind = source.isCrouching() ? NoiseKind.SNEAK
                    : source.isSprinting() ? NoiseKind.SPRINT : NoiseKind.FOOTSTEP;
        } else if (gameEvent == GameEvent.BLOCK_OPEN || gameEvent == GameEvent.BLOCK_CLOSE) {
            kind = NoiseKind.BLOCK;
        } else if (gameEvent == GameEvent.PROJECTILE_SHOOT) {
            kind = NoiseKind.SHOT;
        } else {
            return;
        }

        if (!(source instanceof Player player) || (!player.isCreative() && !player.isSpectator())) {
            broadcastNoise(event.getLevel(), event.getEventPosition(), kind, source, null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && !event.getPlayer().isSpectator()
                && !event.getPlayer().isCreative()) {
            broadcastNoise(level, Vec3.atCenterOf(event.getPos()), NoiseKind.BLOCK, event.getPlayer(), null);
        }
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        broadcastNoise(event.getLevel(), event.getExplosion().getPosition(), NoiseKind.EXPLOSION,
                event.getExplosion().getDirectSourceEntity(), null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        var projectile = event.getProjectile();
        broadcastNoise(projectile.level(), event.getRayTraceResult().getLocation(), NoiseKind.IMPACT,
                projectile.getOwner(), null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)
                || event.getSource().is(DamageTypeTags.IS_EXPLOSION)) {
            return;
        }
        var victim = event.getEntity();
        NoiseKind kind = event.getAmount() >= 6 || victim instanceof Player || victim instanceof WanderingSwordsmanEntity
                ? NoiseKind.ATTACK : NoiseKind.IMPACT;
        broadcastNoise(victim.level(), victim.position(), kind, attacker, victim);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        var victim = event.getEntity();
        broadcastNoise(victim.level(), victim.position(), NoiseKind.DEATH, event.getSource().getEntity(), victim);
    }

    private static void broadcastNoise(Level level, Vec3 pos, NoiseKind kind,
                                       @Nullable Entity source, @Nullable Entity victim) {
        if (level.isClientSide()) {
            return;
        }
        double radius = kind.radius();
        AABB box = new AABB(BlockPos.containing(pos)).inflate(radius);
        for (WanderingSwordsmanEntity swordsman : level.getEntitiesOfClass(WanderingSwordsmanEntity.class, box,
                mob -> mob != source && mob != victim && mob.distanceToSqr(pos) < radius * radius)) {
            swordsman.hearNoise(pos, kind);
        }
    }
}
