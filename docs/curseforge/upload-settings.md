# CurseForge掲載設定

紹介文は `description.md`（日本語・英語併記）、更新履歴は `changelog-1.0.0.md` を使用します。まだ公開・アップロードはしていません。

| 欄 | 入力内容 |
|---|---|
| Project name | MAW A-Life Addon |
| Suggested slug | maw-a-life-addon（空き状況は未確認） |
| Summary (English) | Adds wandering swordsmen with elemental weapons, varied appearances, and Lisp-driven, terrain-aware combat. |
| 概要（日本語） | 属性武器と個体差を持ち、Lispで地形や状況を判断して戦う「放浪剣士」を追加します。 |
| Project type | Minecraft Mods |
| Category候補 | Mobs / Addons / Adventure and RPG（実際の選択肢に合わせる） |
| License | MIT License（リポジトリのLICENSEに対応。本体やクレジット元の権利は別） |
| Source | https://github.com/hrmcngs/The-four-primitives-and-Weapons-addon-ALife |
| Issues | https://github.com/hrmcngs/The-four-primitives-and-Weapons-addon-ALife/issues |
| File display name | MAW A-Life Addon 1.0.0 — Forge 1.20.1 |
| Release type案 | Beta（開発中。安定版での検証を終えるまではReleaseと表記しない） |
| Minecraft | 1.20.1のみ |
| Mod loader | Forgeのみ |
| Java | 17 |
| Environment | Client & Server |
| Required dependency | The four primitives and Weapons / Project ID: 961882 |
| Optional integrations | Curios API / GeckoLib / JEI / Farmer's Delight。連携目的で追加する場合にOptionalとし、必須依存にはしない |
| Upload file | `build/curseforge/maw-alife-addon-1.0.0.jar` |

## 対応本体について

今回のビルド・動作検証にはローカルの本体 `The four primitives and Weapons-1.20.1-7.jar` とForge 47.4.0を使っています。掲載済みの古い本体ファイルとの互換性までは確認していません。古い本体の全バージョンで動くとは書かず、公開する本体とアドオンの組を揃えてください。JARを本体に同梱する必要はありません。

## ギャラリー

`build/curseforge/gallery/` に4Kの撮影画像を用意します。

| ファイル | English caption | 日本語キャプション |
|---|---|---|
| 01-dual-wield.png | Dual-wield combat with elemental weapons | 属性武器を使う二刀流の戦闘 |
| 02-terrain-combat.png | Fighting around obstacles and hazardous terrain | 障害物と危険地形のある場所での戦闘 |
| 03-cliff-retreat.png | Disengaging near a cliff before attacking again | 崖際で離脱し、再び攻める放浪剣士 |

動画は `build/swordsman-recording/swordsman-demo.mp4`（3840×2160、54秒、無音）。60fpsの出力ですが描画不足時はフレームを複製しています。掲載動画は https://www.youtube.com/watch?v=fk1_yb5086w です。紹介文の英語部分に埋め込みと通常のリンクを追加済みです。

プロジェクトアイコンは `icon.png`（正方形PNG）です。`build/curseforge/icon.png` をCurseForgeへ設定してください。同じ画像をMOD一覧用の `logo.png` にも使用しています。本体の刀と既存の小太刀モデルをBlockbenchで交差配置し、真横から撮影した1024×1024の透過PNGです。編集元は `blockbench/alife-crossed-blades.bbmodel` にあります。

## 準備し直す

```bash
bash build.sh --offline
```

生成先は `build/libs/maw-alife-addon-1.0.0.jar`。今回の掲載用コピーと `SHA256SUMS.txt` は `build/curseforge/` にあります。再ビルド後はコピーとチェックサムも更新してください。

## 参考に確認した公式ページ

- [本体のCurseForgeページ](https://www.curseforge.com/minecraft/mc-mods/the-four-primitives-and-weapons)：必須依存先とProject ID。
- [CurseForge公式の作者向け案内](https://blog.curseforge.com/how-to-become-a-curseforge-author/)：ファイル表示名、対象バージョン、ローダー、更新履歴等の設定項目。
- [CurseForge公式のファイル種別の説明](https://support.curseforge.com/support/solutions/articles/9000197242)：Release / Beta / Alphaの扱い。
