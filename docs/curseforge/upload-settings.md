# CurseForge掲載設定

紹介文は `description.md`（日本語・英語併記）、更新履歴は `changelog-1.0.0.md` を使用します。1.0.0を公開済みです（Project ID: 1886964）。次のファイルは、ビルドすると自動で1つ上の番号になります。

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

掲載用画像は `build/curseforge/gallery/01-wandering-swordsman.png`。新規スキンを適用したBlockbenchモデルのプレビューです。ゲーム内の画面ではありません。

以前の戦闘動画 https://www.youtube.com/watch?v=fk1_yb5086w と旧スクリーンショットには、差し替え前のスキンが映っています。紹介文から旧動画の埋め込みを外し、アップロード用galleryから旧画像を除外しました。元のローカル録画は残しています。戦闘動画を再掲載する場合は新スキンで撮り直してください。

アイコンは `icon.png`（1024×1024の透過PNG）。刀と既存の小太刀をBlockbenchで交差配置して撮影した画像で、剣士のスキンは写っていません。編集元は `blockbench/alife-crossed-blades.bbmodel` です。

## 準備し直す

```bash
bash build.sh --offline
```

生成先は `build/libs/maw-alife-addon-<バージョン>.jar`。今回の掲載用コピーと `SHA256SUMS.txt` は `build/curseforge/` にあります。再ビルド後はコピーとチェックサムも更新してください。

## 参考に確認した公式ページ

- [本体のCurseForgeページ](https://www.curseforge.com/minecraft/mc-mods/the-four-primitives-and-weapons)：必須依存先とProject ID。
- [CurseForge公式の作者向け案内](https://blog.curseforge.com/how-to-become-a-curseforge-author/)：ファイル表示名、対象バージョン、ローダー、更新履歴等の設定項目。
- [CurseForge公式のファイル種別の説明](https://support.curseforge.com/support/solutions/articles/9000197242)：Release / Beta / Alphaの扱い。
