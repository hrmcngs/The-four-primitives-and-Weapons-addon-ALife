# MAW A-Life Addon

## English

Meet the Wandering Swordsman: a neutral fighter who uses elemental weapons and reacts to enemies, sounds, and the terrain around him.

This is an addon for [The four primitives and Weapons](https://www.curseforge.com/minecraft/mc-mods/the-four-primitives-and-weapons).

### Gameplay Video

<iframe width="560" height="315" src="https://www.youtube.com/embed/fk1_yb5086w" frameborder="0" allowfullscreen></iframe>

[Watch on YouTube / YouTubeで見る](https://www.youtube.com/watch?v=fk1_yb5086w)

### Features

- **Terrain-aware combat:** checks nearby ground, obstacles, ledges, and damaging blocks before choosing a movement route.
- **Equipment-aware hazards:** considers Frost Walker, Fire Resistance, and leather protection. Reduced damage is still treated as danger when damage remains.
- **Attack and disengage:** approaches, attacks, guards, dodges, and withdraws. After a brief withdrawal, attempts to re-engage instead of watching forever.
- **Individual fighters:** randomized hair color, eye color, hair length, weapon fittings, elements, damage categories, and single- or dual-wield loadouts. These variations persist when the world is saved.
- **Weapon-based attacks:** uses the main mod's weapon systems, including alternating attacks with both hands.
- **Sight and hearing:** investigates sounds and searches for enemies after losing sight of them. Nearby swordsmen on the same team can share information.

### Getting started

Requires **Minecraft 1.20.1**, **Forge**, **Java 17**, and a compatible build of **The four primitives and Weapons**. Install the main mod and this addon in the `mods` folder. For multiplayer, install both on the server and participating clients.

Use the **Wandering Swordsman Spawn Egg** in Creative, or summon one with commands enabled:

```mcfunction
/summon maw_alife_addon:wandering_swordsman ~ ~ ~
```

Swordsmen are neutral toward players until attacked and engage hostile mobs they perceive. Natural spawning is not currently implemented.

### How the AI works

Java observes the world and performs movement and attacks. Embedded Lisp functions evaluate the situation and choose actions. The Lisp rules run inside the JVM; no external Lisp installation or shell process is needed to play.

The embedded evaluator supports the subset used by these rules, rather than a complete Common Lisp environment. Editing the bundled rules requires rebuilding the addon and restarting the game or server.

### Current scope

This is an experimental build. Terrain checks reduce unsafe movement but do not guarantee protection from knockback or every possible fall. Custom mod hazards can use Forge path information or the addon's block tags; custom immunity mechanics may need dedicated integration.

Odachi is excluded from random equipment. The swordsman weapons do not currently have crafting recipes.

### Credits and links

- Main weapon systems: [The four primitives and Weapons](https://www.curseforge.com/minecraft/mc-mods/the-four-primitives-and-weapons).
- Outfit palette based on cheyko's [Feng’yi Lihua](https://www.planetminecraft.com/skin/feng-yi-lihua/).
- AI design inspiration: [AlifePlus](https://github.com/damiansirbu-stalker/AlifePlus).
- [Source code](https://github.com/hrmcngs/The-four-primitives-and-Weapons-addon-ALife) · [Report an issue](https://github.com/hrmcngs/The-four-primitives-and-Weapons-addon-ALife/issues)

---

## 日本語

属性武器を使い、地形や音を見ながら戦う中立Mob「放浪剣士」を追加します。
[The four primitives and Weapons](https://www.curseforge.com/minecraft/mc-mods/the-four-primitives-and-weapons) のアドオンです。

### 主な機能

- **地形を考慮する戦闘**：足場・段差・障害物・崖・ダメージを受けるブロックを調べ、移動先を判断します。
- **装備に応じた危険判定**：氷渡り・火炎耐性・革装備などを考慮します。ダメージが軽減されるだけなら、安全とは判断しません。
- **攻撃と離脱**：接近・攻撃・ガード・回避・撤退を使い分けます。退いた後は再び攻める機会を作ります。
- **個体差**：髪色・目の色・髪の長さ、武器の属性・ダメージ区分・拵え、一刀流・二刀流を抽選します。ワールドを保存しても個体差を維持します。
- **武器に合わせた攻撃**：本体の武器システムを利用し、二刀流では左右交互に攻撃します。
- **視覚と聴覚**：物音の調査や、見失った敵の捜索を行います。同じチームの近くの剣士と情報を共有します。

### 導入・遊び方

**Minecraft 1.20.1 / Forge / Java 17** に対応します。対応する本体MOD「The four primitives and Weapons」と、このアドオンを `mods` フォルダーへ入れてください。マルチプレイではサーバーと参加クライアントの両方に導入します。

クリエイティブの「放浪剣士のスポーンエッグ」、またはコマンドで出せます。

```mcfunction
/summon maw_alife_addon:wandering_swordsman ~ ~ ~
```

プレイヤーには攻撃されるまで中立です。認識した敵対Mobとは交戦します。現在、自然スポーンはありません。

### Lispによる判断

Javaが周囲の情報を集め、Lispが行動を判断し、Javaが移動や攻撃を実行します。LispはJVM内で動作するため、遊ぶ際にLisp処理系のインストールやシェルの起動は不要です。

同梱の評価器は、このAIで使うLispの一部の構文に対応しています。完全なCommon Lisp処理系ではありません。ルールを変更する場合は、再ビルドとゲーム・サーバーの再起動が必要です。

### 現在の範囲

開発中のため、ノックバックによる落下などを完全に防ぐものではありません。他MODの危険ブロックはForgeの経路情報やブロックタグで対応でき、独自の防護効果には個別対応が必要な場合があります。

大太刀は装備抽選から除外しています。剣士用武器のクラフトレシピは未追加です。

### クレジット・リンク

- 武器システム：[The four primitives and Weapons](https://www.curseforge.com/minecraft/mc-mods/the-four-primitives-and-weapons)
- 旅装の配色参考：cheyko氏の [Feng’yi Lihua](https://www.planetminecraft.com/skin/feng-yi-lihua/)
- AI設計の参考：[AlifePlus](https://github.com/damiansirbu-stalker/AlifePlus)
- [ソースコード](https://github.com/hrmcngs/The-four-primitives-and-Weapons-addon-ALife) / [不具合報告](https://github.com/hrmcngs/The-four-primitives-and-Weapons-addon-ALife/issues)
