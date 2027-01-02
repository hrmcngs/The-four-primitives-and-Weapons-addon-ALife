#!/usr/bin/env bash
# Real Minecraft client input in a disposable single-player world; never opens the user's saves.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p build/swordsman-recording
client_report=$(mktemp -d "$PWD/build/swordsman-recording/run.XXXXXX")
client_scratch=$(mktemp -d)
cleanup() {
    for shot in "$client_scratch/client/screenshots/"*.png; do
        if [[ -f "$shot" ]]; then cp "$shot" "$client_report/"; fi
    done
    rm -rf "$client_scratch"
}
trap cleanup EXIT
mkdir -p "$client_scratch/client"
cat > "$client_scratch/client/options.txt" <<'OPTIONS'
renderDistance:4
simulationDistance:5
maxFps:60
guiScale:6
fov:60.0
pauseOnLostFocus:false
lang:ja_jp
tutorialStep:none
soundCategory_master:0.0
OPTIONS
cat > "$client_report/test.gradle" <<'GRADLE'
allprojects {
    afterEvaluate {
        minecraft.runs.client {
            workingDirectory new File(System.getProperty('maw.demoGameDir'))
            mods { maw_alife_addon { source sourceSets.main } }
        }
        def report = new File(System.getProperty('maw.clientSmokeReport'))
        tasks.register('compileSwordsmanDemo', JavaCompile) {
            dependsOn tasks.named('classes')
            source = project.fileTree('tests/demo-client') { include '*.java' }
            classpath = project.sourceSets.main.runtimeClasspath
            destinationDirectory = new File(report, 'classes')
            options.compilerArgs += ['-proc:none']
        }
        tasks.matching { it.name == 'runClient' }.configureEach {
            jvmArgs "-javaagent:${report}/smoke.jar=${report}/result.txt"
            if (System.getProperty('os.name').toLowerCase().contains('mac')) jvmArgs '-XstartOnFirstThread'
            maxHeapSize = '2G'
            args '--width', '960', '--height', '540'
        }
    }
}
GRADLE
client_gradle=(./gradlew)
if [[ -n "${MAW_TEST_GRADLE_INIT:-}" ]]; then client_gradle+=(-I "$MAW_TEST_GRADLE_INIT"); fi
printf 'Client automation report: %s\n' "$client_report"
"${client_gradle[@]}" -Dmaw.demoGameDir="$client_scratch/client" -Dmaw.clientSmokeReport="$client_report" -I "$client_report/test.gradle" compileSwordsmanDemo --offline --console=plain
printf 'Premain-Class: SwordsmanDemoAgent\n' > "$client_report/MANIFEST.MF"
jar cfm "$client_report/smoke.jar" "$client_report/MANIFEST.MF" -C "$client_report/classes" .
if ! "${client_gradle[@]}" -Dmaw.demoGameDir="$client_scratch/client" -Dmaw.clientSmokeReport="$client_report" -I "$client_report/test.gradle" \
    -PdevRunDirectory="$client_scratch/client" runClient -PhiddenWindow --offline -x downloadAssets --console=plain > "$client_report/client.log" 2>&1; then
    tail -90 "$client_report/client.log"
    if [[ -f "$client_report/result.txt" ]]; then cat "$client_report/result.txt"; fi
    exit 1
fi
if [[ ! -f "$client_report/result.txt" ]]; then tail -90 "$client_report/client.log"; echo 'No client automation result'; exit 1; fi
cat "$client_report/result.txt"
grep -qx PASS "$client_report/result.txt"

bash sh/export-swordsman-video.sh "$client_report"
