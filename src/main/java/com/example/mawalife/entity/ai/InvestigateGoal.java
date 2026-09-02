package com.example.mawalife.entity.ai;

import com.example.mawalife.entity.WanderingSwordsmanEntity;

import java.util.EnumSet;

import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

/**
 * 物音・見失った敵の「調査」ゴール
 *
 * SUSPICIOUS: その場で音の方を凝視 → 歩いて見に行く → 周囲を見回す → 何も無ければ平時へ
 * SEARCHING : 最後に敵を見た地点へ小走りで向かい、長めに周囲を捜索する
 *
 * ターゲットを獲得した瞬間（= 知覚で敵を発見した瞬間）に中断され、
 * 本体MODの PlayerLikeAIGoal が戦闘を引き継ぐ。
 */
public class InvestigateGoal extends Goal {

    private enum Phase { STARE, MOVE, SCAN }

    private final WanderingSwordsmanEntity mob;

    private Phase phase = Phase.STARE;
    private int timer;
    private int lookChangeTimer;
    private float scanYaw;
    private Vec3 currentDest;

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
        this.currentDest = mob.getInvestigatePos();
        // 捜索中・緊急の物音（爆発など）は凝視フェーズを飛ばして直行する
        boolean rushed = mob.getAlertState() == AlertState.SEARCHING || mob.isInvestigateUrgent();
        this.phase = rushed ? Phase.MOVE : Phase.STARE;
        this.timer = rushed ? 0 : 25;
        this.lookChangeTimer = 0;
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        Vec3 pos = mob.getInvestigatePos();
        if (pos == null) return;

        // 調査中に新しい物音が入ったら行き先を更新
        if (currentDest == null || currentDest.distanceToSqr(pos) > 1.0) {
            currentDest = pos;
            if (phase == Phase.SCAN) phase = Phase.MOVE;
        }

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
                double speed = mob.getAlertState() == AlertState.SEARCHING ? 1.05 : 0.85;
                mob.getNavigation().moveTo(pos.x, pos.y, pos.z, speed);
                mob.getLookControl().setLookAt(pos.x, pos.y + 1.0, pos.z, 30.0f, 30.0f);
                boolean arrived = mob.position().distanceToSqr(pos) < 2.5 * 2.5;
                if (arrived || (mob.getNavigation().isDone() && mob.tickCount % 20 == 0)) {
                    mob.getNavigation().stop();
                    phase = Phase.SCAN;
                    timer = mob.getAlertState() == AlertState.SEARCHING ? 140 : 80;
                    scanYaw = mob.getYRot();
                }
            }
            case SCAN -> {
                // 周囲をきょろきょろ見回す
                if (--lookChangeTimer <= 0) {
                    lookChangeTimer = 15 + mob.getRandom().nextInt(15);
                    scanYaw = mob.getRandom().nextFloat() * 360.0f;
                }
                double rad = Math.toRadians(scanYaw);
                mob.getLookControl().setLookAt(
                        mob.getX() - Math.sin(rad) * 4.0,
                        mob.getEyeY(),
                        mob.getZ() + Math.cos(rad) * 4.0,
                        10.0f, 30.0f);
                if (--timer <= 0) {
                    // 何も見つからなかった。警戒を解く
                    mob.calmDown();
                }
            }
        }
    }
}
