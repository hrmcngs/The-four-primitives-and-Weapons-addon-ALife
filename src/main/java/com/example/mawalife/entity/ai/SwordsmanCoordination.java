package com.example.mawalife.entity.ai;

import com.example.mawalife.entity.WanderingSwordsmanEntity;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.world.entity.LivingEntity;

import static com.example.mawalife.entity.ai.CombatPolicy.Function.SQUAD_PARAMETERS;
import static com.example.mawalife.entity.ai.CombatPolicy.Function.SQUAD_PRIORITY;

/** Local contact sharing and stable roles among swordsmen already engaging the same enemy. */
public final class SwordsmanCoordination {
    private final WanderingSwordsmanEntity mob;
    private final CombatPolicy.Context policy = new CombatPolicy.Context();

    @Nullable private LivingEntity enemy;
    @Nullable private WanderingSwordsmanEntity anchor;
    private int rank;
    private int size;
    private long nextUpdate;
    private long roleUntil;

    public SwordsmanCoordination(WanderingSwordsmanEntity mob) {
        this.mob = mob;
    }

    public void update(LivingEntity visibleEnemy, long now) {
        if (enemy == visibleEnemy && now < nextUpdate) {
            return;
        }
        policy.run(SQUAD_PARAMETERS);
        double radius = policy.number(0);
        long refresh = (long) policy.number(1);
        long reportLifetime = (long) policy.number(2);
        long roleLifetime = (long) policy.number(3);
        nextUpdate = now + refresh + Math.floorMod(mob.getId(), 4);
        enemy = visibleEnemy;
        anchor = null;
        rank = 0;
        size = 0;

        double radiusSquared = radius * radius;
        List<WanderingSwordsmanEntity> allies = mob.level().getEntitiesOfClass(WanderingSwordsmanEntity.class,
                visibleEnemy.getBoundingBox().inflate(radius), ally -> ally != mob && ally.isAlive()
                        && !ally.isNoAi() && mob.isSquadMate(ally)
                        && ally.distanceToSqr(visibleEnemy) <= radiusSquared
                        && ally.distanceToSqr(mob) <= radiusSquared);
        size = 1;
        double localPriority = priority(mob, visibleEnemy);
        double leadPriority = localPriority;
        WanderingSwordsmanEntity lead = mob;
        for (WanderingSwordsmanEntity ally : allies) {
            if (ally.getTarget() == null) {
                if (ally.distanceToSqr(mob) <= 36 || ally.getSensing().hasLineOfSight(mob)) {
                    ally.receiveContact(visibleEnemy, visibleEnemy.position(), now + reportLifetime);
                }
            }
            if (ally.getTarget() == visibleEnemy) {
                size++;
                double priority = priority(ally, visibleEnemy);
                if (priority > localPriority || (priority == localPriority && ally.getId() < mob.getId())) {
                    rank++;
                }
                if (priority > leadPriority || (priority == leadPriority && ally.getId() < lead.getId())) {
                    lead = ally;
                    leadPriority = priority;
                }
            }
        }

        if (rank > 0) {
            anchor = lead;
            roleUntil = now + roleLifetime;
        }
    }

    private double priority(WanderingSwordsmanEntity ally, LivingEntity target) {
        var weapon = ally.getMainHandItem();
        var attack = MainModCombat.attack(policy, weapon, 0, false);
        return policy.run(SQUAD_PRIORITY, ally.getHealth(), ally.getMaxHealth(),
                MainModCombat.estimateRetaliation(target, ally), ally.distanceTo(target),
                attack.reach(), attack.damage(), attack.windup()).number(0);
    }

    @Nullable
    public WanderingSwordsmanEntity flankAnchor(LivingEntity target, long now) {
        if (target == enemy && anchor != null && anchor.isAlive() && anchor.getTarget() == target
                && mob.isSquadMate(anchor) && now < roleUntil) {
            return anchor;
        }
        return null;
    }

    public int flankRank() {
        return rank;
    }

    public int squadSize() {
        return size;
    }

    public void clear() {
        enemy = null;
        anchor = null;
        rank = 0;
        size = 0;
    }
}
