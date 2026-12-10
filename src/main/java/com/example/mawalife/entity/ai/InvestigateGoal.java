package com.example.mawalife.entity.ai;

import com.example.mawalife.entity.WanderingSwordsmanEntity;

import java.util.EnumSet;

import javax.annotation.Nullable;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import static com.example.mawalife.entity.ai.CombatPolicy.Function.*;
import static com.example.mawalife.entity.ai.CombatPolicy.flag;

/**
 * 物音・見失った敵の「調査」ゴール
 *
 * SUSPICIOUS: その場で音の方を凝視 → 歩いて見に行く → 周囲を見回す → 何も無ければ平時へ
 * SEARCHING : 最後に敵を見た地点へ小走りで向かい、長めに周囲を捜索する
 *
 * ターゲットを獲得した瞬間（= 知覚で敵を発見した瞬間）に中断され、
 * 戦闘ゴールが移動と視線制御を引き継ぐ。
 */
public class InvestigateGoal extends Goal {

    private enum Phase { STARE, MOVE, SCAN }

    private final WanderingSwordsmanEntity mob;
    private final CombatPolicy.Context policy = new CombatPolicy.Context();

    private Phase phase = Phase.STARE;
    private int timer;
    private int lookChangeTimer;
    private int pathRetryTicks;
    private int failedPaths;
    private float scanYaw;
    private Vec3 sourcePos;
    private Vec3 arrivalDirection;
    @Nullable private Vec3 sweepDest;
    private int sweepsStarted;
    private int sweepSide;

    public InvestigateGoal(WanderingSwordsmanEntity mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (mob.getTarget() != null) return false;
        AlertState state = mob.getAlertState();
        return (state == AlertState.SUSPICIOUS || state == AlertState.SEARCHING)
                && mob.getInvestigatePos() != null;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        setSource(mob.getInvestigatePos());
        // 捜索中・緊急の物音（爆発など）は凝視フェーズを飛ばして直行する
        this.timer = (int) policy.run(INVESTIGATION_START,
                flag(mob.getAlertState() == AlertState.SEARCHING), flag(mob.isInvestigateUrgent())).number(0);
        this.phase = this.timer == 0 ? Phase.MOVE : Phase.STARE;
        this.lookChangeTimer = 0;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        Vec3 currentSource = mob.getInvestigatePos();
        if (currentSource == null) return;

        if (sourcePos.distanceToSqr(currentSource) > 1.0) {
            setSource(currentSource);
            if (phase == Phase.SCAN) phase = Phase.MOVE;
        }
        if (phase == Phase.STARE && mob.isInvestigateUrgent()) {
            phase = Phase.MOVE;
        }
        Vec3 pos = sweepDest == null ? sourcePos : sweepDest;
        switch (phase) {
            case STARE -> {
                // まず音のした方を向いてじっと様子を見る（人間的な間）
                mob.getNavigation().stop();
                mob.getLookControl().setLookAt(pos.x, pos.y + 1.0, pos.z, 30.0f, 30.0f);
                if (--timer <= 0) {
                    phase = Phase.MOVE;
                }
            }
            case MOVE -> {
                mob.getLookControl().setLookAt(pos.x, pos.y + 1.0, pos.z, 30.0f, 30.0f);
                double distance = mob.position().distanceToSqr(pos);
                var navigation = mob.getNavigation();
                boolean searching = mob.getAlertState() == AlertState.SEARCHING;
                policy.run(INVESTIGATION_UPDATE, distance, failedPaths, flag(navigation.isDone()), flag(searching), flag(sweepDest != null));
                boolean beginScan = policy.test(0);
                if (!beginScan && mob.tickCount >= pathRetryTicks
                        && (navigation.isDone() || navigation.getTargetPos() == null
                            || !navigation.getTargetPos().closerToCenterThan(pos, 2.0))) {
                    if (!navigation.moveTo(pos.x, pos.y, pos.z, policy.number(1)) || !navigation.getPath().canReach()) {
                        failedPaths++;
                    } else {
                        failedPaths = 0;
                    }
                    pathRetryTicks = mob.tickCount + (int) policy.number(3);
                    beginScan = policy.run(INVESTIGATION_UPDATE, distance, failedPaths,
                            flag(navigation.isDone()), flag(searching), flag(sweepDest != null)).test(0);
                }
                if (beginScan) {
                    navigation.stop();
                    phase = Phase.SCAN;
                    timer = (int) policy.number(2);
                    scanYaw = mob.getYRot();
                }
            }
            case SCAN -> {
                // 周囲をきょろきょろ見回す
                if (--lookChangeTimer <= 0) {
                    policy.run(INVESTIGATION_LOOK, mob.getRandom().nextFloat(), mob.getRandom().nextFloat());
                    lookChangeTimer = (int) policy.number(0);
                    scanYaw = (float) policy.number(1);
                }
                double rad = Math.toRadians(scanYaw);
                mob.getLookControl().setLookAt(
                        mob.getX() - Math.sin(rad) * 4.0,
                        mob.getEyeY(),
                        mob.getZ() + Math.cos(rad) * 4.0,
                        10.0f, 30.0f);
                if (--timer <= 0) {
                    if (policy.run(INVESTIGATE_SWEEP, flag(mob.isInvestigateUrgent()),
                            flag(mob.getAlertState() == AlertState.SEARCHING), sweepsStarted).test(0)) {
                        policy.run(SWEEP_POSITION, arrivalDirection.x, arrivalDirection.z, sweepSide, sweepsStarted++);
                        sweepDest = sourcePos.add(policy.number(0), 0, policy.number(1));
                        failedPaths = 0;
                        pathRetryTicks = 0;
                        phase = Phase.MOVE;
                    } else {
                        mob.calmDown();
                    }
                }
            }
        }
    }
    private void setSource(Vec3 pos) {
        sourcePos = pos;
        Vec3 approach = sourcePos.subtract(mob.position()).multiply(1, 0, 1).normalize();
        arrivalDirection = approach.lengthSqr() > 0 ? approach : new Vec3(0, 0, 1);
        sweepDest = null;
        sweepsStarted = 0;
        sweepSide = (mob.getId() & 1) == 0 ? 1 : -1;
        pathRetryTicks = 0;
        failedPaths = 0;
    }
}
