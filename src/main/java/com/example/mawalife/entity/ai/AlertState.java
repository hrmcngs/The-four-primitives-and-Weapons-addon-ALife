package com.example.mawalife.entity.ai;

/**
 * 放浪剣士の警戒状態（S.T.A.L.K.E.R. の NPC 風）
 *
 * CALM       … 平時。ぶらぶら放浪する
 * SUSPICIOUS … 物音を聞いた。音の方を向いて様子を見てから見に行く
 * SEARCHING  … 敵を見失った。最後に見た地点周辺を捜索する
 * COMBAT     … 交戦中（本体の PlayerLikeAIGoal が制御）
 */
public enum AlertState {
    CALM,
    SUSPICIOUS,
    SEARCHING,
    COMBAT
}
