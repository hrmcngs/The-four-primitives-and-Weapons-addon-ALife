# 放浪剣士のスキン

顔・髪・頭部の外側レイヤーと、露出した手のピクセルをユーザー提供PNGから維持し、服を黒い旅装に変更しています。

- 元ファイル：Downloadsの `43640277d3e29bd7.png`。ユーザーが添付画像の元として指定したものです。
- 再生成用の提供素材：`art/skins/reference-skin.png`。素材全体の作者や利用条件を、この作業で独自に認定したものではありません。
- 服の描画ソース：`scripts/generate-swordsman-skin.cjs`
- PNG読み書き：`scripts/lib/png.cjs`（パレット形式を含めて元ピクセルを保持）
- 配布スキン：`src/main/resources/assets/maw_alife_addon/textures/entity/wandering_swordsman.png`
- [立体プレビュー](swordsman-original-skin.png)：Blockbenchでスリム体型と外側レイヤーを描画。

頭部64×16全体と両手の露出部分を元PNGからそのままコピーします。衣装には陰影と標準の外側レイヤーで厚みを付けています。虹彩のUVは提供スキンの位置に合わせています。ゲーム内の髪・目の個体差機能は継続します。

```bash
node scripts/generate-swordsman-skin.cjs
bash sh/test/test-appearance.sh
bash build.sh --offline
```

テストは元PNGとの頭部・手の完全一致、肌の保持、虹彩UV、衣装レイヤーを検証します。提供素材は配布JARへ未加工のまま同梱しません。スキン全体をゼロから自作したものとは表記しません。
