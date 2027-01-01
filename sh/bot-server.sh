#!/usr/bin/env bash
# 沈んだ庭園のある使い捨てのサーバーを、画面なしで起動する。ボットは本物の通信で入ってくる。
#   sh/test/test-multiplayer.sh と sh/play-with-bots.sh から使う。既存のワールドには触らない。
# 使い方: sh/bot-server.sh <作業フォルダ> <ポート (0 = 空いている所)> <一緒に遊ぶボットの数 (0 = 自動の確認)>
set -euo pipefail
cd "$(dirname "$0")/.."
bots_dir=$1 bots_port=$2 bots_count=$3
bots_gradle=(./gradlew)
if [[ -n "${MAW_TEST_GRADLE_INIT:-}" ]]; then bots_gradle+=(-I "$MAW_TEST_GRADLE_INIT"); fi
mkdir -p "$bots_dir/server"
cat > "$bots_dir/bots.gradle" <<'GRADLE'
allprojects {
    afterEvaluate {
        def scratch = new File(System.getProperty('maw.botsDir'))
        minecraft.runs.server {
            workingDirectory new File(scratch, 'server')
            mods { maw_alife_addon { source sourceSets.main } }
        }
        tasks.register('compileBots', JavaCompile) {
            dependsOn tasks.named('classes')
            source = project.fileTree('tests/multiplayer') { include '*.java' }
            classpath = project.sourceSets.main.runtimeClasspath
            destinationDirectory = new File(scratch, 'classes')
            options.compilerArgs += ['-proc:none']
        }
        tasks.matching { it.name == 'runServer' }.configureEach {
            jvmArgs "-javaagent:${scratch}/bots.jar=${scratch}/result.txt"
            maxHeapSize = '1200M'
            def count = System.getProperty('maw.botsPlay')
            if (count != '0') systemProperty 'maw.bots.play', count
            workingDir new File(scratch, 'server')
        }
    }
}
GRADLE
bots_options=(-Dmaw.botsDir="$bots_dir" -Dmaw.botsPlay="$bots_count" -I "$bots_dir/bots.gradle" --offline --console=plain)
"${bots_gradle[@]}" "${bots_options[@]}" compileBots
printf 'Premain-Class: BotAgent\nCan-Redefine-Classes: true\n' > "$bots_dir/MANIFEST.MF"
jar cfm "$bots_dir/bots.jar" "$bots_dir/MANIFEST.MF" -C "$bots_dir/classes" .
printf 'eula=true\n' > "$bots_dir/server/eula.txt"
cat > "$bots_dir/server/server.properties" <<PROPERTIES
server-ip=127.0.0.1
server-port=$bots_port
online-mode=false
level-seed=${MAW_TEST_SEED:-20260101}
gamemode=survival
difficulty=peaceful
view-distance=8
simulation-distance=8
spawn-protection=0
max-tick-time=0
PROPERTIES
exec "${bots_gradle[@]}" "${bots_options[@]}" -PdevRunDirectory="$bots_dir/server" -PsmokeTest runServer -x downloadAssets
