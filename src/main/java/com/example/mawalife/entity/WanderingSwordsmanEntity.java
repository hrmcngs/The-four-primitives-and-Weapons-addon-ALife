package com.example.mawalife.entity;

import com.example.mawalife.entity.ai.AlertState;
import com.example.mawalife.entity.ai.InvestigateGoal;
import com.example.mawalife.init.AddonItems;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import the_four_primitives_and_weapons.ai.PlayerLikeAIGoal;
import the_four_primitives_and_weapons.damage.ElementType;
import the_four_primitives_and_weapons.damage.ElementalDamageUtils;
import the_four_primitives_and_weapons.damage.ElementalParticles;
import the_four_primitives_and_weapons.util.DamageCalculator;

/**
 * 放浪剣士（Wandering Swordsman）— アドオン製の A-Life Mob
 *
 * S.T.A.L.K.E.R. の敵NPCのような「人間らしい」振る舞いを目標にした実装:
 *
 *   知覚（プレイヤーと同じ条件でしか敵を認識しない）
 *     - 視覚: 視野角120°・視線が通ること・暗いと視程が縮む・スニーク相手はさらに短い
 *     - 聴覚: 足音（歩き/走り/スニークで聞こえる距離が変わる）、
 *              ブロック破壊・爆発・矢の着弾・近くの悲鳴（NoiseEventHandler 経由）
 *     - 発見してもコンマ数秒の反応遅延がある（振り向いて認識してから抜刀）
 *
 *   警戒状態機械（AlertState）
 *     CALM → 物音 → SUSPICIOUS（凝視→見に行く→見回す）→ 何も無ければ CALM
 *     敵を視認 → COMBAT（本体MODの PlayerLikeAIGoal が戦闘制御）
 *     敵を5秒見失う → SEARCHING（最後に見た地点を捜索）→ CALM
 *
 *   攻撃への反応
 *     - 攻撃が来たら確率で回避（横っ飛びで完全回避）またはガード（正面のみ、大幅軽減+パリィ音）
 *     - 背後からの攻撃はガードできず、回避率も下がる
 *     - 飛来する矢などは着弾前に察知してサイドステップ
 *
 * 本体MODから借りているもの:
 *   - {@link PlayerLikeAIGoal} … 交戦中の移動・回避・コンボ攻撃（A-Life AI 本体）
 *   - {@link ElementalDamageUtils} / {@link DamageCalculator} … 属性付与とダメージ計算
 *
 * 重要: 本体の ALifeAIBridge は canAttack() で敵候補を絞るため、
 * canAttack() を「知覚済みの敵だけ true」にすることで
 * 壁の向こうや背後の敵を勝手に発見しない（= 全知でない）ようにしている。
 */
public class WanderingSwordsmanEntity extends PathfinderMob {

    /** 本体 A-Life のティア（1:一般兵 〜 4:英雄級）。特異点と同格の3。 */
    private static final int AI_TIER = 3;

    private static final String NBT_IS_SLIM = "IsSlim";

    // ===== 知覚パラメータ =====
    private static final double SIGHT_RANGE_MIN = 8.0;   // 真っ暗闇での視程
    private static final double SIGHT_RANGE_MAX = 24.0;  // 明所での視程
    private static final double FOV_COS = 0.5;           // cos60° → 視野角120°
    private static final double CLOSE_SENSE_RANGE = 2.5; // これより近いと視野外でも気づく
    private static final int PERCEPTION_MEMORY_TICKS = 200;  // 知覚した敵を覚えている時間
    private static final int TARGET_LOST_TICKS = 100;        // 見失ってから捜索に移るまで(5秒)

    /** 知覚済みの敵 (UUID → 忘れる時刻 gameTime)。canAttack はここに居る相手にしか通らない */
    private final Map<UUID, Long> perceivedEnemies = new HashMap<>();

    private AlertState alertState = AlertState.CALM;
    @Nullable private Vec3 investigatePos;
    private boolean investigateUrgent;
    @Nullable private Vec3 lastKnownTargetPos;

    /** 視界に入ったがまだ「認識」していない敵（反応遅延中） */
    @Nullable private LivingEntity pendingSpotted;
    private int spotReactionTicks;

    private int ticksSinceTargetSeen;
    private int dodgeCooldown;
    private int guardCooldown;
    private int dodgeMovementTicks;
    private int combatStuckTicks;
    private int chargeCooldown;
    private int chargeTicks;
    private boolean chargeHit;
    @Nullable private Vec3 dodgeMovement;

    /** 見た目（0: 通常, 1: スリム）。-1 のあいだは未決定。 */
    private int isSlim = -1;

    public WanderingSwordsmanEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);

        // アドオン自身の刀に本体の属性システムで風属性を焼き込む
        ItemStack weapon = new ItemStack(AddonItems.GRAY_KATANA.get());
        ElementalDamageUtils.setElement(weapon, ElementType.WIND, 3);
        this.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        this.setDropChance(EquipmentSlot.MAINHAND, 0.15f);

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
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));

        // 本体の A-Life AI。交戦中（ターゲット知覚済み）のみ動かす。
        // 素の PlayerLikeAIGoal は canUse()==常時true で MOVE/LOOK を占有してしまい、
        // 下の調査・放浪ゴールが一切動けなくなるため、ターゲットが居るときに限定する。
        this.goalSelector.addGoal(1, new PlayerLikeAIGoal(this, AI_TIER) {
            @Override
            public boolean canUse() {
                return super.canUse() && WanderingSwordsmanEntity.this.getTarget() != null;
            }

            @Override
            public boolean canContinueToUse() {
                return canUse();
            }
        });

        // 物音の調査・見失った敵の捜索
        this.goalSelector.addGoal(2, new InvestigateGoal(this));

        // 平時の放浪
        this.goalSelector.addGoal(4, new WaterAvoidingRandomStrollGoal(this, 0.6));
        this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));

        // 中立: 殴られたら殴り返す。自分から見つけた敵は知覚システム(tick)が engage する
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, WanderingSwordsmanEntity.class));
    }

    // =========================================================
    // 知覚ゲート — ALifeAIBridge / TargetingConditions はここを通る
    // =========================================================

    @Override
    public boolean canAttack(LivingEntity target) {
        if (target instanceof WanderingSwordsmanEntity) {
            return false;
        }
        if (target instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        // 知覚した敵しか攻撃対象にしない（壁の向こう・背後の敵を勝手に狙わない）
        if (!isPerceived(target)) {
            return false;
        }
        return super.canAttack(target);
    }

    private boolean isPerceived(LivingEntity e) {
        Long until = perceivedEnemies.get(e.getUUID());
        return until != null && until >= this.level().getGameTime();
    }

    /** 敵として認識する（記憶にも残す） */
    public void perceive(LivingEntity e, int memoryTicks) {
        perceivedEnemies.put(e.getUUID(), this.level().getGameTime() + memoryTicks);
        this.lastKnownTargetPos = e.position();
    }

    // =========================================================
    // 毎tickの知覚処理
    // =========================================================

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide || !this.isAlive()) {
            return;
        }

        if (dodgeCooldown > 0) dodgeCooldown--;
        if (guardCooldown > 0) guardCooldown--;
        if (chargeCooldown > 0) chargeCooldown--;

        // PlayerLikeAIGoal は回避直後の次tickにも経路移動を設定するため、
        // setDeltaMovement だけでは横跳びが即座に打ち消されることがある。
        // 短時間だけ回避速度を優先し、クライアントにも速度変更を同期する。
        tickTargetMemory();

        if (this.tickCount % 5 == 0) {
            pruneMemory();
            tickVision();
            if (this.getTarget() == null) {
                tickFootstepHearing();
            }
        }
        tickPendingSpot();
    }

    /** 現在のターゲットの追跡: 見えている間は位置を更新し、5秒見失ったら捜索へ */
    private void tickTargetMemory() {
        LivingEntity target = this.getTarget();
        if (target == null) {
            return;
        }
        if (!target.isAlive() || target.isRemoved()) {
            this.setTarget(null);
            calmDown();
            return;
        }
        if (canPerceiveVisually(target)) {
            ticksSinceTargetSeen = 0;
            perceive(target, PERCEPTION_MEMORY_TICKS);
            alertState = AlertState.COMBAT;
        } else if (++ticksSinceTargetSeen > TARGET_LOST_TICKS) {
            // 完全に見失った。最後に見た地点を捜索する
            perceivedEnemies.remove(target.getUUID());
            Vec3 searchPos = lastKnownTargetPos != null ? lastKnownTargetPos : target.position();
            this.setTarget(null);
            this.setLastHurtByMob(null);
            beginInvestigate(searchPos, true, AlertState.SEARCHING);
        }
    }

    /** 視覚スキャン: 視界内の敵対Mobを発見する（反応遅延つき） */
    private void tickVision() {
        // 既に知覚済みの相手は見えていれば記憶を更新（隠れ直されるまで覚えている）
        for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(SIGHT_RANGE_MAX),
                e -> e != this && e.isAlive() && perceivedEnemies.containsKey(e.getUUID()))) {
            if (canPerceiveVisually(e)) {
                perceive(e, PERCEPTION_MEMORY_TICKS);
            }
        }

        if (this.getTarget() != null || pendingSpotted != null) {
            return;
        }

        // 新規発見の対象: 敵対Mobのみ（プレイヤーは中立なので攻撃されるまで狙わない）
        for (Monster monster : this.level().getEntitiesOfClass(Monster.class,
                this.getBoundingBox().inflate(SIGHT_RANGE_MAX),
                m -> m.isAlive() && canPerceiveVisually(m))) {
            // 発見。ただし人間なので即断即決はしない — 少し凝視してから交戦
            pendingSpotted = monster;
            spotReactionTicks = 4 + this.random.nextInt(5);
            break;
        }
    }

    /** 反応遅延: 視認した相手を凝視し、遅延が切れた時点でまだ見えていれば交戦 */
    private void tickPendingSpot() {
        if (pendingSpotted == null) {
            return;
        }
        if (!pendingSpotted.isAlive() || this.getTarget() != null) {
            pendingSpotted = null;
            return;
        }
        this.getLookControl().setLookAt(pendingSpotted, 30.0f, 30.0f);
        if (--spotReactionTicks <= 0) {
            LivingEntity spotted = pendingSpotted;
            pendingSpotted = null;
            if (canPerceiveVisually(spotted)) {
                engage(spotted);
            } else {
                // 一瞬見えたが消えた。今の位置を見に行く
                beginInvestigate(spotted.position(), false, AlertState.SUSPICIOUS);
            }
        }
    }

    /** 聴覚スキャン: 近くで動く者の足音を聞く（見えていない相手のみ） */
    private void tickFootstepHearing() {
        for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class,
                this.getBoundingBox().inflate(16.0),
                e -> e != this && e.isAlive()
                        && (e instanceof Player || e instanceof Monster)
                        && !(e instanceof WanderingSwordsmanEntity))) {

            if (e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;

            double speed = e.getDeltaMovement().horizontalDistance();
            if (speed < 0.04 || !e.onGround()) continue;  // 立ち止まり・空中は無音扱い

            double radius;
            if (e.isCrouching()) {
                radius = 2.5;                 // スニークはほぼ無音（プレイヤーと同じ感覚）
            } else if (e.isSprinting()) {
                radius = 14.0;                // 走ると遠くまで聞こえる
            } else {
                radius = 7.0;                 // 歩き
            }

            if (this.distanceTo(e) <= radius && !canPerceiveVisually(e)) {
                hearNoise(e.position(), false);
                break;
            }
        }
    }

    /** 飛来する矢などを察知してサイドステップ（正面〜側面から来たものだけ） */
    private void tickProjectileSense() {
        if (dodgeCooldown > 0) {
            return;
        }
        for (Projectile p : this.level().getEntitiesOfClass(Projectile.class,
                this.getBoundingBox().inflate(8.0))) {
            if (p.getOwner() == this) continue;
            Vec3 vel = p.getDeltaMovement();
            if (vel.lengthSqr() < 0.25) continue;  // 落ちているだけの矢は無視

            Vec3 toMe = this.position().add(0, this.getBbHeight() * 0.5, 0).subtract(p.position());
            double dist = toMe.length();
            if (dist > 8.0 || dist < 0.001) continue;
            if (vel.normalize().dot(toMe.normalize()) < 0.9) continue;  // こちらへ向かっていない

            // 背後から音もなく飛んでくる矢は避けられない
            boolean inView = isInFieldOfView(p.position()) || dist < 3.0;
            if (!inView) continue;

            sidestep(p.position());
            dodgeCooldown = 30;

            // 射手の方向は「音がした」扱いで警戒する
            if (p.getOwner() instanceof LivingEntity shooter && shooter != this) {
                if (canPerceiveVisually(shooter)) {
                    engage(shooter);
                } else {
                    hearNoise(shooter.position(), true);
                }
            }
            break;
        }
    }

    /** 記憶の掃除 */
    private void pruneMemory() {
        long now = this.level().getGameTime();
        Iterator<Map.Entry<UUID, Long>> it = perceivedEnemies.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) it.remove();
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
        double light = this.level().getMaxLocalRawBrightness(e.blockPosition()) / 15.0;
        double range = SIGHT_RANGE_MIN + (SIGHT_RANGE_MAX - SIGHT_RANGE_MIN) * light;
        if (e.isCrouching()) range *= 0.6;
        if (e.isInvisible()) range *= 0.35;

        double dist = this.distanceTo(e);
        if (dist > range) return false;
        if (dist > CLOSE_SENSE_RANGE && !isInFieldOfView(e.position())) return false;
        return this.hasLineOfSight(e);
    }

    /** 視野角120°の判定（真後ろは見えない） */
    private boolean isInFieldOfView(Vec3 pos) {
        // 高低差を含めると、近距離の相手の足元が「背後」判定になってしまう。
        // 回避方向の判定には水平視野を使う。
        Vec3 look = this.getViewVector(1.0f).multiply(1, 0, 1).normalize();
        Vec3 dir = pos.subtract(this.position()).multiply(1, 0, 1).normalize();
        if (look.lengthSqr() < 0.001 || dir.lengthSqr() < 0.001) return true;
        return look.dot(dir) > FOV_COS;
    }

    // =========================================================
    // 警戒状態の遷移
    // =========================================================

    /** 敵を認識して交戦に入る */
    public void engage(LivingEntity enemy) {
        perceive(enemy, PERCEPTION_MEMORY_TICKS);
        alertState = AlertState.COMBAT;
        ticksSinceTargetSeen = 0;
        investigatePos = null;
        if (this.getTarget() == null) {
            this.setTarget(enemy);
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.ANGRY_VILLAGER,
                    this.getX(), this.getEyeY() + 0.5, this.getZ(), 1, 0, 0, 0, 0);
        }
        this.playSound(SoundEvents.VINDICATOR_AMBIENT, 1.0f, 0.85f);
    }

    /** 物音を聞いた（近距離の直接聴覚・NoiseEventHandler の両方から呼ばれる） */
    public void hearNoise(Vec3 pos, boolean urgent) {
        if (alertState == AlertState.COMBAT || this.getTarget() != null) {
            return;
        }
        // ごく近く・背後からの物音には振り向く
        if (this.position().distanceToSqr(pos) < 5 * 5 && !isInFieldOfView(pos)) {
            this.getLookControl().setLookAt(pos.x, pos.y + 1.0, pos.z, 60.0f, 60.0f);
        }
        AlertState next = (alertState == AlertState.SEARCHING) ? AlertState.SEARCHING : AlertState.SUSPICIOUS;
        beginInvestigate(pos, urgent, next);
    }

    private void beginInvestigate(Vec3 pos, boolean urgent, AlertState state) {
        this.investigatePos = pos;
        this.investigateUrgent = urgent;
        this.alertState = state;
    }

    /** 警戒解除（InvestigateGoal が捜索を終えたときに呼ぶ） */
    public void calmDown() {
        this.alertState = AlertState.CALM;
        this.investigatePos = null;
        this.investigateUrgent = false;
        this.ticksSinceTargetSeen = 0;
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
                .add(Attributes.ATTACK_DAMAGE, 7.0)     // 倍率1.5倍で10.5
                .add(Attributes.ARMOR, 6.0)
                .add(Attributes.ARMOR_TOUGHNESS, 1.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.1)
                .add(Attributes.ATTACK_KNOCKBACK, 0.4)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        // 攻撃は本体ModのLivingAttackEvent/MobWeaponAttackHandlerへそのまま流す。
        return super.doHurtTarget(target);
    }

    /**
     * 攻撃を受けたとき: 人間のように回避 or ガードを試みる
     *
     * - 回避: 横っ飛びで完全回避（クールダウンあり）。正面からの攻撃ほど避けやすい
     * - ガード: 正面からの攻撃のみ。刀で受けて75%軽減 + パリィ音
     * - 背後からの奇襲はどちらも決まりにくい（アドオンのダガーの背後特化と好相性）
     */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        // ガードと回避の判断も本体ModのPlayerLikeAIGoalに一本化する。
        return super.hurt(source, amount);
    }

    /** 攻撃者を敵として認識する（回避で無傷でも忘れない） */
    private void noticeAttacker(LivingEntity attacker) {
        if (attacker instanceof Player p && (p.isCreative() || p.isSpectator())) {
            return;
        }
        perceive(attacker, PERCEPTION_MEMORY_TICKS * 2);
        engage(attacker);
        // 姿の見えない攻撃者なら、攻撃が飛んできた方向を警戒する
        if (!canPerceiveVisually(attacker)) {
            this.getLookControl().setLookAt(attacker, 60.0f, 60.0f);
        }
    }

    /** 脅威と垂直方向へ横っ飛び */
    private void sidestep(Vec3 threatPos) {
        Vec3 away = this.position().subtract(threatPos).multiply(1, 0, 1);
        if (away.lengthSqr() < 0.001) {
            away = this.getViewVector(1.0f).scale(-1).multiply(1, 0, 1);
        }
        Vec3 side = new Vec3(-away.z, 0, away.x).normalize();
        if (this.random.nextBoolean()) {
            side = side.scale(-1);
        }
        Vec3 jump = side.scale(0.5).add(away.normalize().scale(0.15)).add(0, 0.32, 0);
        this.getNavigation().stop();
        this.dodgeMovement = new Vec3(jump.x, 0, jump.z);
        this.dodgeMovementTicks = 6;
        this.setDeltaMovement(jump.x, Math.max(this.getDeltaMovement().y, jump.y), jump.z);
        this.hasImpulse = true;
        this.hurtMarked = true;

        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CLOUD,
                    this.getX(), this.getY() + 0.2, this.getZ(), 6, 0.2, 0.1, 0.2, 0.02);
        }
        this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.8f, 1.5f);
    }

    /** 経路AIによる上書きを防ぎ、横跳びを見える長さだけ維持する。 */
    private void tickDodgeMovement() {
        if (dodgeMovementTicks <= 0 || dodgeMovement == null) return;
        this.getNavigation().stop();
        double scale = 0.65 + 0.35 * (dodgeMovementTicks / 6.0);
        Vec3 step = dodgeMovement.scale(0.38 * scale);
        this.move(MoverType.SELF, step);
        this.setDeltaMovement(step.x, this.getDeltaMovement().y, step.z);
        this.hasImpulse = true;
        this.hurtMarked = true;
        if (--dodgeMovementTicks == 0) dodgeMovement = null;
    }

    /** プレイヤー通常攻撃と同じ系統の、全属性色が前方へ広がる斬撃軌跡。 */
    private void emitKatanaSlashParticles() {
        if (!(this.level() instanceof ServerLevel serverLevel)) return;
        Vec3 forward = this.getViewVector(1.0f).multiply(1, 0, 1).normalize();
        if (forward.lengthSqr() < 0.001) return;

        Vec3 side = new Vec3(-forward.z, 0, forward.x);
        ElementType[] colors = {
                ElementType.ICE, ElementType.ELECTRIC, ElementType.CORROSION,
                ElementType.HOLY, ElementType.DARK, ElementType.FIRE,
                ElementType.WIND, ElementType.THUNDER, ElementType.WATER,
                ElementType.MIASMA, ElementType.BLOOD, ElementType.ERASURE,
                ElementType.SOUL, ElementType.SOUL_FIRE
        };

        // 奥へ進むほど横幅が増える扇形。画像のように視界一面へ色が混ざる密度にする。
        int colorIndex = this.random.nextInt(colors.length);
        for (double distance = 0.8; distance <= 8.0; distance += 0.55) {
            double halfWidth = 0.7 + distance * 0.72;
            int columns = 4 + (int) (distance * 1.25);
            for (int column = 0; column < columns; column++) {
                double lateral = columns == 1 ? 0.0
                        : -halfWidth + (halfWidth * 2.0 * column / (columns - 1));
                Vec3 point = this.position().add(forward.scale(distance)).add(side.scale(lateral));
                ParticleOptions dust = ElementalParticles.dustOf(colors[colorIndex++ % colors.length]);
                ElementalParticles.sendForced(serverLevel, dust,
                        point.x, this.getY() + 0.55 + this.random.nextDouble() * 1.15, point.z,
                        2, 0.22, 0.28, 0.22, 0.012);
            }
        }
    }

    /** 本体AIが有効な経路を作れなかった場合だけ、ターゲットへの再経路探索を行う。 */
    private void tickCombatMovementFallback() {
        LivingEntity target = this.getTarget();
        if (target == null || dodgeMovementTicks > 0 || !target.isAlive()) {
            combatStuckTicks = 0;
            return;
        }

        double horizontalSpeed = this.getDeltaMovement().horizontalDistanceSqr();
        if (this.distanceToSqr(target) > 3.25 * 3.25 && horizontalSpeed < 0.0025) {
            combatStuckTicks++;
            if (combatStuckTicks >= 10 && (this.getNavigation().isDone() || this.tickCount % 10 == 0)) {
                this.getNavigation().moveTo(target, 1.15);
                combatStuckTicks = 0;
            }
        } else {
            combatStuckTicks = 0;
        }
    }

    /**
     * 本体PlayerLikeAIGoalで刀に無効化されているチャージと、近接の読み合いを補完する。
     * 通常AIも残すため、攻撃・コンボの本体実装とは共存する。
     */
    private void tickPlayerLikeCombat() {
        LivingEntity target = this.getTarget();
        if (target == null || !target.isAlive()) {
            chargeTicks = 0;
            chargeHit = false;
            return;
        }

        double distance = this.distanceTo(target);
        this.getLookControl().setLookAt(target, 45.0f, 45.0f);

        // プレイヤーが剣を振り始めた瞬間を読んで回避する。
        if (target.swinging && distance <= 4.0 && dodgeCooldown <= 0
                && chargeTicks <= 0 && this.onGround() && this.random.nextFloat() < 0.45f) {
            sidestep(target.position());
            dodgeCooldown = 35;
            return;
        }

        // 接近戦では正面に立ち尽くさず、左右へ細かく位置を変える。
        if (chargeTicks <= 0 && dodgeMovementTicks <= 0 && distance >= 1.8 && distance <= 4.5
                && this.tickCount % 12 == 0) {
            float side = this.random.nextBoolean() ? 0.75f : -0.75f;
            this.getMoveControl().strafe(0.2f, side);
        }

        // 本体AIはkatanaをチャージ対象外にしているため、刀用の踏み込み斬りを実装。
        if (chargeTicks <= 0 && chargeCooldown <= 0 && distance >= 4.0 && distance <= 10.0
                && this.hasLineOfSight(target)) {
            chargeTicks = 10;
            chargeCooldown = 120;
            chargeHit = false;
            this.getNavigation().stop();
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                    SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 1.0f, 0.8f);
        }

        if (chargeTicks > 0) {
            this.getNavigation().stop();
            Vec3 direction = target.position().subtract(this.position()).multiply(1, 0, 1).normalize();
            Vec3 step = direction.scale(0.46);
            this.move(MoverType.SELF, step);
            this.setDeltaMovement(step.x, Math.max(this.getDeltaMovement().y, 0.08), step.z);
            this.hasImpulse = true;
            this.hurtMarked = true;

            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.CLOUD,
                        this.getX(), this.getY() + 0.2, this.getZ(), 4, 0.15, 0.05, 0.15, 0.01);
                serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        this.getX(), this.getEyeY(), this.getZ(), 2, 0.2, 0.2, 0.2, 0.03);
            }

            if (!chargeHit && this.distanceTo(target) <= 2.6) {
                chargeHit = true;
                this.swing(InteractionHand.MAIN_HAND);
                this.doHurtTarget(target);
            }
            if (--chargeTicks == 0) chargeHit = false;
        }
    }

    // =========================================================
    // NBT / 見た目
    // =========================================================

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putInt(NBT_IS_SLIM, this.isSlim);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        if (compound.contains(NBT_IS_SLIM)) {
            this.isSlim = compound.getInt(NBT_IS_SLIM);
        }
    }

    /** 見た目のモデルタイプ（0: 通常, 1: スリム）。レンダラーから参照する。 */
    public int getSkinType() {
        return this.isSlim;
    }

    public void setSkinType(int type) {
        this.isSlim = type;
    }
}
