package com.example.mawalife.entity.ai;

import com.example.mawalife.entity.WanderingSwordsmanEntity;
import com.example.mawalife.entity.ai.CombatPolicy.Action;
import com.example.mawalife.entity.ai.MainModCombat.Attack;

import java.util.EnumSet;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static com.example.mawalife.entity.ai.CombatPolicy.Function.*;
import static com.example.mawalife.entity.ai.CombatPolicy.flag;

import the_four_primitives_and_weapons.damage.ElementType;
import the_four_primitives_and_weapons.damage.ElementalDamageUtils;
import the_four_primitives_and_weapons.skill.PlayerSkillData.AttackSlot;
import the_four_primitives_and_weapons.util.DamageCalculator;

public final class SwordsmanCombatGoal extends Goal {
    private final WanderingSwordsmanEntity mob;

    private final CombatPolicy.Context policy = new CombatPolicy.Context();
    private double closing;
    private double lateral;
    private float guardDamageScale;
    @Nullable private LivingEntity activeTarget;
    @Nullable private Vec3 lastObservedTarget;
    private Vec3 targetVelocity = Vec3.ZERO;
    private long lastObservedAt;
    private long searchStartedAt = -1;
    private float searchYaw;
    private ItemStack attackWeapon = ItemStack.EMPTY;
    @Nullable private Attack preparedAttack;
    @Nullable private Attack committedAttack;
    private boolean committedDash;
    private boolean guardMotion;
    private boolean dashMotion;
    private long nextDashAt;
    private long refreshAttackAt;
    @Nullable private Vec3 progressPosition;
    private long lastProgressAt;
    private int failedPaths;
    @Nullable private Vec3 strikeDirection;
    @Nullable private Vec3 pathDestination;
    @Nullable private Action movement;
    @Nullable private Projectile incomingShot;
    private long strikeAt;
    private long recoverUntil;
    private long guardUntil;
    private long nextGuardAt;
    private long nextDodgeAt;
    private long dodgeUntil;
    private long nextPathAt;
    private long nextZigzagTurn;
    private long nextProjectileCheck;
    private long squadFlankStartedAt = -1;
    private long squadFlankBlockedUntil;
    private int combo;
    private int flankSide = 1;

    public SwordsmanCombatGoal(WanderingSwordsmanEntity mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        LivingEntity target = mob.getTarget();
        return (target != null && mob.canAttack(target)) || findIncomingShot(mob.level().getGameTime()) != null;
    }

    @Override
    public boolean canContinueToUse() {
        return mob.level().getGameTime() < dodgeUntil || canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void stop() {
        activeTarget = null;
        resetObservation();
        clearStrike();
        preparedAttack = null;
        attackWeapon = ItemStack.EMPTY;
        searchStartedAt = -1;
        squadFlankStartedAt = -1;
        squadFlankBlockedUntil = 0;
        nextPathAt = 0;
        guardUntil = 0;
        combo = 0;
        stopMoving();
    }

    public boolean tryGuard(LivingEntity attacker) {
        boolean matching = attacker == activeTarget && mob.getTarget() == attacker;
        if (!matching) {
            return false;
        }
        long now = mob.level().getGameTime();
        Action response = policy.run(GUARD_ON_HIT, flag(matching),
                flag(mob.getMainHandItem().getItem() instanceof SwordItem), flag(MainModCombat.isStaggered(mob)),
                flag(now < guardUntil), flag(now >= nextGuardAt && MainModCombat.usesMotion(
                        mob.getMainHandItem(), AttackSlot.SHIFT_RIGHT_CLICK, "guard")), flag(now < dodgeUntil),
                flag(committedAttack != null), mob.getRandom().nextFloat()).action();
        if (response == Action.GUARD) {
            beginGuard(now);
            return true;
        }
        return response == Action.HOLD_GUARD;
    }

    public float guardDamageScale() {
        return guardDamageScale;
    }

    private void beginGuard(long now) {
        stopMoving();
        policy.run(GUARD_PARAMETERS);
        guardUntil = now + (long) policy.number(0);
        nextGuardAt = now + (long) policy.number(1);
        guardDamageScale = (float) policy.number(2);
        mob.playSound(SoundEvents.ARMOR_EQUIP_IRON, 0.65f, 1.2f);
    }

    @Override
    public void tick() {
        long now = mob.level().getGameTime();
        LivingEntity target = mob.getTarget();
        if (target != activeTarget) {
            stop();
            activeTarget = target;
            flankSide = mob.getRandom().nextBoolean() ? 1 : -1;
        }

        if (MainModCombat.isStaggered(mob)) {
            clearStrike();
            guardUntil = 0;
            stopMoving();
            return;
        }

        Projectile shot = findIncomingShot(now);
        if (shot != null && dodge(shot, now)) {
            clearStrike();
            guardUntil = 0;
            incomingShot = null;
            if (target == null) {
                mob.hearNoise(shot.position(), NoiseKind.IMPACT);
            }
            return;
        }
        if (now < dodgeUntil || target == null || !target.isAlive() || !mob.canAttack(target)) {
            return;
        }

        if (!mob.canSeeCombatTarget(target)) {
            if (committedAttack != null) {
                clearStrike();
                recoverUntil = Math.max(recoverUntil, now + 6);
            }
            resetObservation();
            guardUntil = 0;
            Vec3 lastSeen = mob.getLastKnownTargetPos();
            Action action = policy.run(LOST_TARGET_ACTION, flag(lastSeen != null),
                    lastSeen == null ? 0 : mob.distanceToSqr(lastSeen)).action();
            if (action == Action.FOLLOW_LAST && lastSeen != null) {
                mob.getLookControl().setLookAt(lastSeen.x, lastSeen.y + 1.0, lastSeen.z);
                moveTo(Action.APPROACH, lastSeen, 1.0, now, null);
            } else {
                stopMoving();
                scanLastSeenArea(now);
            }
            return;
        }

        searchStartedAt = -1;
        observe(target, now);
        if (preparedAttack == null || !ItemStack.matches(attackWeapon, mob.getMainHandItem()) || now >= refreshAttackAt) {
            if (committedAttack != null && !ItemStack.matches(attackWeapon, mob.getMainHandItem())) {
                clearStrike();
                recoverUntil = now + 6;
            }
            attackWeapon = mob.getMainHandItem().copy();
            preparedAttack = MainModCombat.attack(policy, attackWeapon, combo, false);
            guardMotion = MainModCombat.usesMotion(attackWeapon, AttackSlot.SHIFT_RIGHT_CLICK, "guard");
            dashMotion = MainModCombat.usesMotion(attackWeapon, AttackSlot.DASH, "dash_rush");
            refreshAttackAt = now + 40;
        }

        double distance = mob.distanceTo(target);
        double radius = target.getBbWidth() * 0.5;
        double reach = preparedAttack.reach() + radius;
        boolean ready = now >= recoverUntil;
        double projected = distance;
        if (ready && distance <= reach && committedAttack == null && targetVelocity.horizontalDistanceSqr() > 0) {
            double lead = policy.run(STRIKE_LEAD, preparedAttack.windup()).number(0);
            projected = Math.sqrt(mob.distanceToSqr(predict(target, lead, 1.1)));
        }

        boolean ranged = target instanceof RangedAttackMob || (target.isUsingItem()
                && target.getUseItem().getItem() instanceof ProjectileWeaponItem);
        boolean dashFollowUp = policy.run(DASH_AFTER_DODGE, flag(dodgeUntil > 0), now - dodgeUntil).test(0);
        boolean canDash = now >= nextDashAt && dashMotion;
        Action action = policy.run(COMBAT_ACTION, distance, Math.abs(target.getY() - mob.getY()), reach,
                projected, closing, lateral, mob.getHealth() / mob.getMaxHealth(),
                flag(target instanceof Creeper creeper && creeper.getSwellDir() > 0),
                flag(target.swinging), target.swingTime, flag(target.swinging && mob.isInFieldOfView(target.position())),
                flag(target.isBlocking()), flag(target.isBlocking() && facingMob(target)), flag(ranged),
                flag(ready), flag(now >= nextGuardAt && guardMotion), flag(now < guardUntil), flag(committedAttack != null),
                flag(canDash), flag(dashFollowUp), flag(mob.onGround())).action();

        if (action == Action.WINDUP) {
            finishStrike(target, now);
            return;
        }
        if (action == Action.HOLD_GUARD) {
            return;
        }
        if (committedAttack != null) {
            clearStrike();
            recoverUntil = now + 6;
        }
        mob.getLookControl().setLookAt(target, 45.0f, 45.0f);
        if (trySquadFlank(action, target, distance, now)) {
            return;
        }

        switch (action) {
            case GUARD -> beginGuard(now);
            case STRIKE -> beginStrike(target, preparedAttack, now, false);
            case DASH -> {
                Attack dash = MainModCombat.attack(policy, attackWeapon, combo, true);
                if (distance <= dash.reach() + radius) {
                    beginStrike(target, dash, now, true);
                    nextDashAt = now + (long) policy.run(DASH_PARAMETERS, flag(false)).number(0);
                } else {
                    approach(target, now);
                }
            }
            case HOLD -> stopMoving();
            case APPROACH -> approach(target, now);
            case RETREAT, FLANK, ZIGZAG -> maneuver(action, target, now);
            default -> throw new IllegalStateException("Unexpected combat action " + action);
        }
    }

    private boolean trySquadFlank(Action action, LivingEntity target, double distance, long now) {
        var coordination = mob.coordination();
        var anchor = coordination.flankAnchor(target, now);
        if (anchor == null || now < squadFlankBlockedUntil) {
            squadFlankStartedAt = -1;
            return false;
        }

        policy.run(SQUAD_FLANK, action.ordinal(), mob.getX() - target.getX(), mob.getZ() - target.getZ(),
                anchor.getX() - target.getX(), anchor.getZ() - target.getZ(),
                coordination.flankSide(), distance);
        if (!policy.test(0)) {
            squadFlankStartedAt = -1;
            return false;
        }
        if (squadFlankStartedAt < 0) {
            squadFlankStartedAt = now;
        }
        if (now - squadFlankStartedAt >= 56 || (movement == Action.TEAM_FLANK && failedPaths >= 2)) {
            stopMoving();
            squadFlankBlockedUntil = now + 40;
            squadFlankStartedAt = -1;
            return false;
        }
        if (now < nextPathAt) {
            return true;
        }

        Vec3 destination = target.position().add(policy.number(1), 0, policy.number(2));
        double speed = policy.number(3);
        moveTo(Action.TEAM_FLANK, destination, speed, now, target);
        return true;
    }

    private void approach(LivingEntity target, long now) {
        if (now >= nextPathAt) {
            double lead = pursuitLead(target);
            double speed = policy.run(PURSUIT_SPEED, closing, lateral).number(0);
            moveTo(Action.APPROACH, predict(target, lead, 1.6), speed, now, target);
        }
    }

    private void scanLastSeenArea(long now) {
        if (searchStartedAt < 0) {
            searchStartedAt = now;
            searchYaw = mob.getYHeadRot();
        }
        policy.run(SCAN_HEADING, searchYaw, now - searchStartedAt);
        mob.getLookControl().setLookAt(mob.getX() + policy.number(0), mob.getEyeY(),
                mob.getZ() + policy.number(1), 30, 30);
    }

    private void observe(LivingEntity target, long now) {
        Vec3 position = target.position();
        if (lastObservedTarget != null) {
            policy.run(FILTER_VELOCITY, targetVelocity.x, targetVelocity.z,
                    position.x - lastObservedTarget.x, position.z - lastObservedTarget.z, now - lastObservedAt);
            targetVelocity = new Vec3(policy.number(0), 0, policy.number(1));
        }
        lastObservedTarget = position;
        lastObservedAt = now;
        policy.run(RELATIVE_MOTION, position.x - mob.getX(), position.z - mob.getZ(),
                targetVelocity.x, targetVelocity.z);
        closing = policy.number(0);
        lateral = policy.number(1);
    }

    private void resetObservation() {
        lastObservedTarget = null;
        targetVelocity = Vec3.ZERO;
    }

    private double pursuitLead(LivingEntity target) {
        return policy.run(PURSUIT_LEAD, mob.distanceTo(target), closing,
                mob.getAttributeValue(Attributes.MOVEMENT_SPEED)).number(0);
    }

    private Vec3 predict(LivingEntity target, double leadTicks, double maxOffset) {
        policy.run(PREDICTION, targetVelocity.x, targetVelocity.z, leadTicks, maxOffset);
        return target.position().add(policy.number(0), 0, policy.number(1));
    }

    private void beginStrike(LivingEntity target, Attack attack, long now, boolean dash) {
        stopMoving();
        double lead = policy.run(STRIKE_LEAD, attack.windup()).number(0);
        strikeDirection = horizontalDirection(predict(target, lead, 1.1).subtract(mob.position()));
        if (strikeDirection.lengthSqr() == 0) {
            strikeDirection = horizontalDirection(mob.getLookAngle());
        }
        committedAttack = attack;
        committedDash = dash;
        strikeAt = now + attack.windup();
        mob.playSound(SoundEvents.ARMOR_EQUIP_IRON, 0.55f, dash ? 0.75f : 1.0f);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(dash ? ParticleTypes.CRIT : ParticleTypes.ENCHANT,
                    mob.getX(), mob.getEyeY(), mob.getZ(), 6, 0.3, 0.2, 0.3, 0.02);
        }
    }

    private void finishStrike(LivingEntity target, long now) {
        Vec3 aim = mob.position().add(strikeDirection.scale(3.0));
        mob.getLookControl().setLookAt(aim.x, mob.getEyeY(), aim.z);
        if (now < strikeAt) {
            return;
        }

        Attack attack = committedAttack;
        Vec3 direction = strikeDirection;
        if (committedDash && mob.onGround()) {
            policy.run(DASH_PARAMETERS, flag(ElementalDamageUtils.getElementType(attackWeapon) == ElementType.WIND));
            if (canStepToward(direction, policy.number(3))) {
                launch(direction, policy.number(1), policy.number(2));
                nextPathAt = now + (long) policy.number(4);
                mob.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0f, 1.4f);
            }
        }
        clearStrike();

        Vec3 offset = target.position().subtract(mob.position());
        double forward = offset.x * direction.x + offset.z * direction.z;
        double lateral = offset.z * direction.x - offset.x * direction.z;
        boolean sameHeight = target.getBoundingBox().maxY >= mob.getY() + 0.2
                && target.getBoundingBox().minY <= mob.getY() + mob.getBbHeight();
        mob.swing(InteractionHand.MAIN_HAND);
        if (sameHeight && attack.hits(policy, forward, lateral, target.getBbWidth() * 0.5)) {
            ItemStack weapon = mob.getMainHandItem();
            if (weapon.isEmpty()) {
                mob.doHurtTarget(target);
            } else if (DamageCalculator.dealDamage(mob, target, attack.damage(), weapon) > 0) {
                DamageCalculator.applyNormalKnockback(mob, target, weapon);
            }
            combo = (combo + 1) % 3;
        } else {
            combo = 0;
        }
        preparedAttack = null;
        recoverUntil = now + attack.recovery();
    }

    private void clearStrike() {
        committedAttack = null;
        strikeDirection = null;
        committedDash = false;
    }

    private boolean facingMob(LivingEntity target) {
        Vec3 facing = horizontalDirection(target.getLookAngle());
        Vec3 toward = horizontalDirection(mob.position().subtract(target.position()));
        return facing.dot(toward) > 0;
    }

    private void maneuver(Action action, LivingEntity target, long now) {
        if (action == Action.RETREAT) {
            guardUntil = 0;
            if (movement != action) {
                stopMoving();
            }
        }
        if (now < nextPathAt) {
            return;
        }

        if (action == Action.ZIGZAG && now >= nextZigzagTurn) {
            flankSide = -flankSide;
            nextZigzagTurn = now + (long) policy.run(ZIGZAG_TURN_DELAY).number(0);
        }
        Vec3 origin = mob.position();
        Vec3 predicted = predict(target, pursuitLead(target), 1.4);
        Vec3 facing = horizontalDirection(target.getLookAngle());
        policy.run(MANEUVER, action.ordinal(), predicted.x - origin.x, predicted.z - origin.z,
                facing.x, facing.z, mob.distanceTo(target), closing, lateral, flankSide, failedPaths);
        double targetHeight = predicted.y - origin.y;
        Vec3 offset = new Vec3(policy.number(0), action == Action.FLANK ? targetHeight : 0, policy.number(1));
        Vec3 alternative = new Vec3(policy.number(2), action == Action.RETREAT ? 0 : targetHeight, policy.number(3));
        double speed = policy.number(4);
        Vec3 primary = origin.add(offset);
        Vec3 secondary = origin.add(alternative);
        boolean primaryOpen = offset.lengthSqr() >= 0.01 && hasFloor(primary);
        boolean secondaryOpen = !primaryOpen && alternative.lengthSqr() >= 0.01
                && (action == Action.ZIGZAG || hasFloor(secondary));
        Action route = policy.run(MANEUVER_ROUTE, action.ordinal(), flag(primaryOpen), flag(secondaryOpen),
                failedPaths).action();
        Vec3 destination = switch (route) {
            case WAYPOINT -> primary;
            case ALTERNATE -> {
                if (action == Action.FLANK) flankSide = -flankSide;
                yield secondary;
            }
            case DETOUR -> DefaultRandomPos.getPosAway(mob, 5, 3, target.position());
            case DIRECT -> predicted;
            default -> throw new IllegalStateException("Unexpected maneuver route " + route);
        };
        if (destination == null) {
            nextPathAt = now + 8;
            return;
        }
        moveTo(action, destination, speed, now, action == Action.RETREAT ? null : target);
        if (failedPaths > 0 && action != Action.RETREAT) {
            flankSide = -flankSide;
        }
    }

    private boolean hasFloor(Vec3 destination) {
        BlockPos floor = BlockPos.containing(destination.add(0, -0.15, 0));
        return mob.level().getBlockState(floor).isFaceSturdy(mob.level(), floor, Direction.UP);
    }

    private void moveTo(Action action, Vec3 destination, double speed, long now, @Nullable LivingEntity target) {
        if (now < nextPathAt) {
            return;
        }

        var navigation = mob.getNavigation();
        policy.run(ROUTE_PLAN, flag(progressPosition != null),
                progressPosition == null ? 0 : mob.distanceToSqr(progressPosition), now - lastProgressAt,
                flag(movement == action), flag(navigation.isStuck()), flag(navigation.isDone()),
                pathDestination == null ? Double.POSITIVE_INFINITY : pathDestination.distanceToSqr(destination),
                failedPaths, flag(target != null), flag(action == Action.APPROACH || action == Action.ZIGZAG));
        Action route = policy.action();
        if (policy.test(1)) {
            progressPosition = mob.position();
            lastProgressAt = now;
        }
        boolean stuck = policy.test(2);
        if (route == Action.KEEP_PATH) {
            navigation.setSpeedModifier(speed);
            mob.setSprinting(speed >= 1.2);
            nextPathAt = now + 4;
            return;
        }

        movement = action;
        pathDestination = destination;
        if (stuck) {
            navigation.stop();
            lastProgressAt = now;
        }
        boolean found = switch (route) {
            case DETOUR -> {
                Vec3 detour = DefaultRandomPos.getPosTowards(mob, 5, 3, target.position(), Math.PI / 2);
                yield detour != null && navigation.moveTo(detour.x, detour.y, detour.z, speed);
            }
            case DIRECT -> navigation.moveTo(target, speed);
            case WAYPOINT -> navigation.moveTo(destination.x, destination.y, destination.z, speed);
            default -> throw new IllegalStateException("Unexpected path action " + route);
        };

        policy.run(ROUTE_FEEDBACK, flag(found), flag(found && navigation.getPath().canReach()), failedPaths);
        failedPaths = (int) policy.number(0);
        nextPathAt = now + (long) policy.number(1);
        mob.setSprinting(found && speed >= 1.2);
    }

    private void stopMoving() {
        mob.getNavigation().stop();
        mob.setSprinting(false);
        movement = null;
        pathDestination = null;
        progressPosition = null;
        failedPaths = 0;
    }

    @Nullable
    private Projectile findIncomingShot(long now) {
        if (now < nextDodgeAt || !mob.onGround()) {
            return null;
        }
        if (now < nextProjectileCheck) {
            return incomingShot != null && incomingShot.isAlive() ? incomingShot : null;
        }
        nextProjectileCheck = now + (long) policy.run(PROJECTILE_SAMPLE_DELAY, flag(mob.getTarget() != null)).number(0);
        incomingShot = null;
        AABB body = mob.getBoundingBox().inflate(0.3);
        double nearest = Double.POSITIVE_INFINITY;
        for (Projectile projectile : mob.level().getEntitiesOfClass(Projectile.class,
                body.inflate(11.0), SwordsmanCombatGoal::isDangerousProjectile)) {
            Vec3 start = projectile.position();
            Vec3 motion = projectile.getDeltaMovement();
            double distance = mob.distanceToSqr(start);
            if (!policy.run(PROJECTILE_CANDIDATE, distance, nearest, motion.lengthSqr(),
                    flag(mob.isInFieldOfView(start))).test(0)) {
                continue;
            }
            var impact = body.clip(start, start.add(motion.scale(6.0)));
            if (impact.isEmpty()) {
                continue;
            }
            Entity owner = projectile.getOwner();
            if (owner == mob || (owner != null && mob.isAlliedTo(owner))
                    || !mob.getSensing().hasLineOfSight(projectile)
                    || mob.level().clip(new ClipContext(start, impact.get(), ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE, mob)).getType() != HitResult.Type.MISS) {
                continue;
            }
            nearest = distance;
            incomingShot = projectile;
        }
        return incomingShot;
    }

    private static boolean isDangerousProjectile(Projectile projectile) {
        return projectile instanceof AbstractArrow || projectile instanceof AbstractHurtingProjectile
                || projectile instanceof ShulkerBullet;
    }

    private boolean dodge(Projectile shot, long now) {
        Vec3 motion = shot.getDeltaMovement();
        policy.run(DODGE_DIRECTION, motion.x, motion.z, flankSide);
        Vec3 side = new Vec3(policy.number(0), 0, policy.number(1));
        if (side.lengthSqr() < 0.01) {
            return false;
        }
        policy.run(DODGE_PARAMETERS);
        double landingDistance = policy.number(4);
        if (!canStepToward(side, landingDistance)) {
            side = side.scale(-1);
            if (!canStepToward(side, landingDistance)) {
                return false;
            }
        }

        stopMoving();
        launch(side, policy.number(2), policy.number(3));
        nextDodgeAt = now + (long) policy.number(0);
        dodgeUntil = now + (long) policy.number(1);
        mob.playSound(SoundEvents.ENDER_PEARL_THROW, 0.8f, 1.5f);
        if (mob.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 0.2, mob.getZ(),
                    5, 0.2, 0.1, 0.2, 0.02);
        }
        return true;
    }

    private void launch(Vec3 direction, double speed, double lift) {
        mob.setDeltaMovement(direction.x * speed, Math.max(lift, mob.getDeltaMovement().y), direction.z * speed);
        mob.hasImpulse = true;
        mob.hurtMarked = true;
    }

    private boolean canStepToward(Vec3 direction, double distance) {
        Vec3 landing = direction.scale(distance);
        return mob.level().noCollision(mob, mob.getBoundingBox().expandTowards(landing))
                && !mob.level().noCollision(mob, mob.getBoundingBox().move(landing).move(0, -0.6, 0));
    }

    private static Vec3 horizontalDirection(Vec3 direction) {
        return new Vec3(direction.x, 0, direction.z).normalize();
    }
}
