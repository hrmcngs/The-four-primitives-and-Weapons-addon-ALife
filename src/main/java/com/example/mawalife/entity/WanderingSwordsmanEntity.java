package com.example.mawalife.entity;

import com.example.mawalife.entity.ai.AlertState;
import com.example.mawalife.entity.ai.CombatPolicy;
import com.example.mawalife.entity.ai.InvestigateGoal;
import com.example.mawalife.entity.ai.NoiseKind;
import com.example.mawalife.entity.ai.SwordsmanCombatGoal;
import com.example.mawalife.entity.ai.SwordsmanCoordination;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;


import static com.example.mawalife.entity.ai.CombatPolicy.Function.*;
import static com.example.mawalife.entity.ai.CombatPolicy.flag;

/** 知覚した相手を追い、状況に応じて戦う中立の剣士。 */
public class WanderingSwordsmanEntity extends PathfinderMob {

    private static final EntityDataAccessor<Integer> HAIR_COLOR = SynchedEntityData.defineId(WanderingSwordsmanEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EYE_COLOR = SynchedEntityData.defineId(WanderingSwordsmanEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HAIR_LENGTH = SynchedEntityData.defineId(WanderingSwordsmanEntity.class, EntityDataSerializers.INT);

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HAIR_COLOR, 0);
        entityData.define(EYE_COLOR, 0);
        entityData.define(HAIR_LENGTH, 0);
    }

    public int getHairColorIndex() { return entityData.get(HAIR_COLOR); }
    public int getEyeColorIndex() { return entityData.get(EYE_COLOR); }
    public int getHairLength() { return entityData.get(HAIR_LENGTH); }

    private static final String NBT_IS_SLIM = "IsSlim";
    private static final String NBT_COMBAT_STYLE = "CombatStyle";

    private final CombatPolicy.Context perception = new CombatPolicy.Context();
    private final SwordsmanCoordination coordination = new SwordsmanCoordination(this);
    @Nullable private Vec3 lastSoundPos;
    private long lastSoundAt;
    private double lastSoundScore;
    private boolean lastSoundUrgent;
    @Nullable private LivingEntity reportedEnemy;
    @Nullable private Vec3 reportedPosition;
    private long reportUntil;

    private AlertState alertState = AlertState.CALM;
    @Nullable private Vec3 investigatePos;
    private boolean investigateUrgent;
    @Nullable private Vec3 lastKnownTargetPos;

    @Nullable private LivingEntity pendingSpotted;
    @Nullable private Vec3 spottedPos;
    private int spotReactionTicks;

    @Nullable private LivingEntity perceivedEnemy;
    private long perceivedUntil;
    private long lastSeenAt;
    @Nullable private LivingEntity checkedTarget;
    private int targetSightTick = -1;
    private boolean targetVisible;
    private SwordsmanCombatGoal combatGoal;

    /** 見た目（0: 通常, 1: スリム）。-1 のあいだは未決定。 */
    private int isSlim = -1;
    private final boolean defaultAggressive;
    private boolean aggressive;
    private boolean offhandAttackContext;

    @Override
    public ItemStack getMainHandItem() {
        return offhandAttackContext ? super.getOffhandItem() : super.getMainHandItem();
    }

    public float strikeWithHand(LivingEntity target, InteractionHand hand, float baseDamage) {
        ItemStack weapon = getItemInHand(hand);
        boolean previous = offhandAttackContext;
        offhandAttackContext = hand == InteractionHand.OFF_HAND;
        try {
            return the_four_primitives_and_weapons.util.DamageCalculator.dealDamage(this, target, baseDamage, weapon);
        } finally {
            offhandAttackContext = previous;
        }
    }


    public WanderingSwordsmanEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
        if (!world.isClientSide) {
            entityData.set(HAIR_COLOR, random.nextInt(SwordsmanAppearance.HAIR.length));
            entityData.set(EYE_COLOR, random.nextInt(SwordsmanAppearance.EYES.length));
            entityData.set(HAIR_LENGTH, random.nextInt(SwordsmanAppearance.LENGTHS));
        }
        this.defaultAggressive = this.random.nextBoolean();
        this.aggressive = this.defaultAggressive;

        // Equipment is rolled once; vanilla HandItems NBT preserves both weapons.
        if (!world.isClientSide) {
            var loadout = SwordsmanLoadouts.roll(random.nextInt(SwordsmanLoadouts.TOTAL_WEIGHT));
            setItemInHand(InteractionHand.MAIN_HAND, SwordsmanEquipment.create(loadout.main(), random));
            setItemInHand(InteractionHand.OFF_HAND, SwordsmanEquipment.create(loadout.off(), random));
        }
        this.setDropChance(EquipmentSlot.MAINHAND, 0.15f);
        this.setDropChance(EquipmentSlot.OFFHAND, 0.15f);

        // 旅装（軽装）
        this.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
        this.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.LEATHER_BOOTS));
        this.setDropChance(EquipmentSlot.CHEST, 0.1f);
        this.setDropChance(EquipmentSlot.FEET, 0.1f);

        if (this.isSlim == -1) {
            this.isSlim = this.random.nextInt(2);
        }
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level world) {
        return new com.example.mawalife.entity.ai.SwordsmanNavigation(this,world);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));

        this.combatGoal = new SwordsmanCombatGoal(this);
        this.goalSelector.addGoal(1, combatGoal);

        // 物音の調査・見失った敵の捜索
        this.goalSelector.addGoal(2, new InvestigateGoal(this));

        // 平時の放浪
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.6));
        this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return target != null && target == perceivedEnemy && this.level().getGameTime() <= perceivedUntil && isEnemyCandidate(target);
    }

    @Override
    public boolean isAlliedTo(Entity other) {
        return super.isAlliedTo(other) || other instanceof WanderingSwordsmanEntity ally && isSquadMate(ally);
    }

    public boolean isSquadMate(WanderingSwordsmanEntity other) {
        return this.getTeam() == other.getTeam();
    }

    public boolean canHitWithWeapon(LivingEntity target) { return isEnemyCandidate(target); }

    private boolean isEnemyCandidate(LivingEntity target) {
        return target != this && target.isAlive() && !target.isRemoved()
                && !(target instanceof WanderingSwordsmanEntity) && !this.isAlliedTo(target)
                && !(target instanceof Player player && (player.isCreative() || player.isSpectator()))
                && super.canAttack(target);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || !this.isAlive() || this.isNoAi()) {
            return;
        }

        LivingEntity target = this.getTarget();
        long now = this.level().getGameTime();
        if (target != null) {
            if (!canAttack(target)) {
                this.setTarget(null);
                calmDown();
            } else if (canSeeCombatTarget(target)) {
                remember(target, target.position());
                coordination.update(target, now);
                if ((tickCount + getId()) % 30 == 0 && combatGoal.canChangeTarget()) {
                    reconsiderTarget(target);
                }
            } else if (perception.run(MEMORY_EXPIRED, now - lastSeenAt).test(0)) {
                Vec3 destination = lastKnownTargetPos;
                this.setTarget(null);
                this.setLastHurtByMob(null);
                calmDown();
                if (destination != null) {
                    beginInvestigate(destination, true, AlertState.SEARCHING);
                }
            }
        } else {
            if (alertState == AlertState.COMBAT) {
                calmDown();
            }
            tickReportedContact(now);
            if (this.getTarget() == null && pendingSpotted == null && perception.run(PERCEPTION_SAMPLE, this.tickCount, this.getId()).test(0)) {
                scanSurroundings();
            }
        }
        tickPendingSpot();
    }

    public boolean canSeeCombatTarget(LivingEntity target) {
        if (targetSightTick != this.tickCount || checkedTarget != target) {
            targetSightTick = this.tickCount;
            checkedTarget = target;
            targetVisible = canPerceiveVisually(target);
        }
        return targetVisible;
    }

    @Nullable
    public Vec3 getLastKnownTargetPos() {
        return lastKnownTargetPos;
    }

    public SwordsmanCoordination coordination() {
        return coordination;
    }

    public void receiveContact(LivingEntity enemy, Vec3 seenAt, long expiresAt) {
        if (this.getTarget() != null || !isEnemyCandidate(enemy)) {
            return;
        }
        long now = this.level().getGameTime();
        if (reportedEnemy != null && reportedEnemy != enemy && now < reportUntil) {
            return;
        }

        boolean newContact = reportedEnemy != enemy || now >= reportUntil;
        boolean moved = reportedPosition == null || reportedPosition.distanceToSqr(seenAt) > 4;
        reportedEnemy = enemy;
        reportUntil = expiresAt;
        if (newContact || moved) {
            reportedPosition = seenAt;
            beginInvestigate(seenAt, true, AlertState.SEARCHING);
        }
    }

    private void tickReportedContact(long now) {
        LivingEntity enemy = reportedEnemy;
        if (enemy == null) {
            return;
        }
        if (now >= reportUntil || enemy.level() != this.level() || !isEnemyCandidate(enemy)) {
            clearContact();
        } else if (canSeeCombatTarget(enemy)) {
            clearContact();
            engage(enemy);
        }
    }

    private void clearContact() {
        reportedEnemy = null;
        reportedPosition = null;
        reportUntil = 0;
    }

    private void reconsiderTarget(LivingEntity current) {
        double bestScore = combatGoal.targetPreference(current) + 2.5;
        LivingEntity preferred = current;
        for (Mob candidate : level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(10),
                entity -> entity != current && entity instanceof Enemy && isEnemyCandidate(entity))) {
            if (canPerceiveVisually(candidate)) {
                double score = combatGoal.targetPreference(candidate);
                if (score > bestScore) {
                    preferred = candidate;
                    bestScore = score;
                }
            }
        }
        if (preferred != current) engage(preferred);
    }

    private void scanSurroundings() {
        Mob nearestEnemy = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (Mob candidate : this.level().getEntitiesOfClass(Mob.class,
                this.getBoundingBox().inflate(perception.run(VISION_MAX_RANGE).number(0)),
                entity -> entity instanceof Enemy && isEnemyCandidate(entity))) {
            double distance = this.distanceToSqr(candidate);
            if (distance < nearestDistance && canPerceiveVisually(candidate)) {
                nearestEnemy = candidate;
                nearestDistance = distance;
            }
        }

        if (nearestEnemy != null) {
            pendingSpotted = nearestEnemy;
            spottedPos = nearestEnemy.position();
            spotReactionTicks = (int) perception.run(SPOTTING_DELAY, this.random.nextFloat()).number(0);
        }
    }

    private void tickPendingSpot() {
        if (pendingSpotted == null) {
            return;
        }
        if (!isEnemyCandidate(pendingSpotted) || this.getTarget() != null) {
            pendingSpotted = null;
            spottedPos = null;
            return;
        }

        Vec3 noticedAt = spottedPos;
        this.getLookControl().setLookAt(noticedAt.x, noticedAt.y + 1.0, noticedAt.z, 30.0f, 30.0f);
        if (--spotReactionTicks <= 0) {
            LivingEntity spotted = pendingSpotted;
            pendingSpotted = null;
            spottedPos = null;
            if (canPerceiveVisually(spotted)) {
                engage(spotted);
            } else {
                beginInvestigate(noticedAt, false, AlertState.SUSPICIOUS);
            }
        }
    }

    // =========================================================
    // 視覚・聴覚の判定
    // =========================================================

    /**
     * プレイヤー相当の視覚判定:
     * 距離（明るさ・スニーク・透明化で変動）+ 視野角120° + 視線が通ること
     */
    public boolean canPerceiveVisually(LivingEntity e) {
        double distance = this.distanceToSqr(e);
        float yaw = this.getYHeadRot() * Mth.DEG_TO_RAD;
        if (!perception.run(VISION_CANDIDATE, distance, e.getX() - this.getX(), e.getZ() - this.getZ(),
                -Mth.sin(yaw), Mth.cos(yaw)).test(0)) {
            return false;
        }
        return perception.run(VISION_DISTANCE, distance, this.level().getMaxLocalRawBrightness(e.blockPosition()),
                flag(e.isCrouching()), flag(e.isInvisible())).test(0) && this.getSensing().hasLineOfSight(e);
    }

    /** 水平視野角120°。高低差だけの相手は前後を区別しない。 */
    public boolean isInFieldOfView(Vec3 pos) {
        float yaw = this.getYHeadRot() * Mth.DEG_TO_RAD;
        return perception.run(FIELD_OF_VIEW, pos.x - this.getX(), pos.z - this.getZ(),
                -Mth.sin(yaw), Mth.cos(yaw)).test(0);
    }

    // =========================================================
    // 警戒状態の遷移
    // =========================================================

    private void remember(LivingEntity enemy, Vec3 position) {
        long now = this.level().getGameTime();
        perceivedEnemy = enemy;
        perceivedUntil = now + (long) perception.run(MEMORY_LENGTH).number(0);
        lastSeenAt = now;
        lastKnownTargetPos = position;
        alertState = AlertState.COMBAT;
    }

    private void engage(LivingEntity enemy) {
        remember(enemy, enemy.position());
        clearContact();
        investigatePos = null;
        this.setTarget(enemy);
        if (this.getTarget() != enemy) {
            calmDown();
            return;
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.ANGRY_VILLAGER,
                    this.getX(), this.getEyeY() + 0.5, this.getZ(), 1, 0, 0, 0, 0);
        }
        this.playSound(SoundEvents.VINDICATOR_AMBIENT, 1.0f, 0.85f);
    }

    public void hearNoise(Vec3 pos, NoiseKind kind) {
        if (this.level().isClientSide || !this.isAlive() || this.isNoAi()
                || alertState == AlertState.COMBAT || this.getTarget() != null) {
            return;
        }

        double distance = this.distanceToSqr(pos);
        long now = this.level().getGameTime();
        long age = lastSoundPos == null ? 101 : Math.max(0, now - lastSoundAt);
        boolean sameSource = lastSoundPos != null && lastSoundPos.distanceToSqr(pos) <= 6.25;
        boolean fixedSearch = alertState == AlertState.SEARCHING && investigatePos != null;
        double score = soundScore(distance, kind, false);
        if (!acceptSound(score, age, sameSource, kind.urgent(), fixedSearch)) {
            return;
        }

        BlockPos sourceBlock = BlockPos.containing(pos);
        var obstruction = this.level().clip(new ClipContext(this.getEyePosition(), pos.add(0, 0.5, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        if (obstruction.getType() != HitResult.Type.MISS && !sourceBlock.equals(obstruction.getBlockPos())) {
            score = soundScore(distance, kind, true);
            if (!acceptSound(score, age, sameSource, kind.urgent(), fixedSearch)) {
                return;
            }
        }

        lastSoundPos = pos;
        lastSoundAt = now;
        lastSoundScore = score;
        lastSoundUrgent = kind.urgent();
        if (perception.run(NOISE_TURN, distance, flag(isInFieldOfView(pos))).test(0)) {
            this.getLookControl().setLookAt(pos.x, pos.y + 1, pos.z, 60, 60);
        }
        beginInvestigate(pos, kind.urgent(), fixedSearch ? AlertState.SEARCHING : AlertState.SUSPICIOUS);
    }

    private double soundScore(double distance, NoiseKind kind, boolean occluded) {
        return perception.run(SOUND_SCORE, distance, kind.radius(), kind.strength(),
                flag(occluded), flag(kind.urgent())).number(0);
    }

    private boolean acceptSound(double score, long age, boolean sameSource, boolean urgent, boolean fixedSearch) {
        return perception.run(SOUND_PRIORITY, score, lastSoundScore, age, flag(sameSource), flag(urgent),
                flag(lastSoundUrgent), flag(fixedSearch)).test(0);
    }

    private void beginInvestigate(Vec3 pos, boolean urgent, AlertState state) {
        this.investigatePos = pos;
        this.investigateUrgent = urgent;
        this.alertState = state;
    }

    /** 警戒解除（InvestigateGoal が捜索を終えたときに呼ぶ） */
    public void calmDown() {
        this.alertState = AlertState.CALM;
        this.coordination.clear();
        this.investigatePos = null;
        this.investigateUrgent = false;
        this.perceivedEnemy = null;
        this.checkedTarget = null;
        this.lastKnownTargetPos = null;
    }

    public AlertState getAlertState() {
        return alertState;
    }

    @Nullable
    public Vec3 getInvestigatePos() {
        return investigatePos;
    }

    public boolean isInvestigateUrgent() {
        return investigateUrgent;
    }

    // =========================================================
    // 属性・戦闘
    // =========================================================

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_SPEED, 4.0)
                .add(Attributes.ATTACK_DAMAGE, 7.0)     // 倍率1.5倍で10.5
                .add(Attributes.ARMOR, 6.0)
                .add(Attributes.ARMOR_TOUGHNESS, 1.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.1)
                .add(Attributes.ATTACK_KNOCKBACK, 0.4)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (this.level().isClientSide || this.isNoAi()
                || !(source.getEntity() instanceof LivingEntity attacker) || !isEnemyCandidate(attacker)) {
            return super.hurt(source, amount);
        }

        boolean melee = source.getDirectEntity() == attacker
                && !source.is(DamageTypeTags.BYPASSES_SHIELD) && !source.is(DamageTypeTags.IS_EXPLOSION);
        boolean guarded = combatGoal != null && (melee && isInFieldOfView(attacker.position())
                && combatGoal.tryGuard(attacker)
                || source.is(DamageTypeTags.IS_PROJECTILE) && !source.is(DamageTypeTags.BYPASSES_SHIELD)
                && source.getDirectEntity() != null && isInFieldOfView(source.getDirectEntity().position())
                && combatGoal.canGuardProjectile());
        boolean hit = super.hurt(source, guarded ? amount * combatGoal.guardDamageScale() : amount);
        if (hit && this.isAlive()) {
            if (guarded) {
                this.playSound(SoundEvents.SHIELD_BLOCK, 0.9f, 1.2f);
            }
            LivingEntity target = this.getTarget();
            if ((target == null || (combatGoal.canChangeTarget() && target != attacker && !canSeeCombatTarget(target)))
                    && (melee || canPerceiveVisually(attacker))) {
                engage(attacker);
            } else if (target == null && source.getDirectEntity() != null) {
                hearNoise(source.getDirectEntity().position(), NoiseKind.ATTACK);
            }
        }
        return hit;
    }

    // =========================================================
    // NBT / 見た目
    // =========================================================

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt("HairColor", getHairColorIndex());
        compound.putInt("EyeColor", getEyeColorIndex());
        compound.putInt("HairLength", getHairLength());
        compound.putInt(NBT_IS_SLIM, this.isSlim);
        compound.putString(NBT_COMBAT_STYLE, this.aggressive ? "aggressive" : "cautious");
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains("HairColor", 3)) entityData.set(HAIR_COLOR, SwordsmanAppearance.clamp(compound.getInt("HairColor"), SwordsmanAppearance.HAIR.length));
        if (compound.contains("EyeColor", 3)) entityData.set(EYE_COLOR, SwordsmanAppearance.clamp(compound.getInt("EyeColor"), SwordsmanAppearance.EYES.length));
        if (compound.contains("HairLength", 3)) entityData.set(HAIR_LENGTH, SwordsmanAppearance.clamp(compound.getInt("HairLength"), SwordsmanAppearance.LENGTHS));
        this.aggressive = switch (compound.getString(NBT_COMBAT_STYLE)) {
            case "aggressive" -> true;
            case "cautious" -> false;
            default -> this.defaultAggressive;
        };
        if (compound.contains(NBT_IS_SLIM)) {
            this.isSlim = compound.getInt(NBT_IS_SLIM);
        }
    }

    public boolean isAggressive() {
        return this.aggressive;
    }

    /** 見た目のモデルタイプ（0: 通常, 1: スリム）。レンダラーから参照する。 */
    public int getSkinType() {
        return this.isSlim;
    }

    public void setSkinType(int type) {
        this.isSlim = type;
    }
}
