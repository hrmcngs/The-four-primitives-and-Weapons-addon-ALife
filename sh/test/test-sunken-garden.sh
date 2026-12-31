#!/usr/bin/env bash
# Sunken garden worldgen checks in a disposable loopback-only Forge server.
# No existing worlds, player accounts or running game processes are used.
set -euo pipefail
cd "$(dirname "$0")/../.."
smoke_gradle=(./gradlew)
if [[ -n "${MAW_TEST_GRADLE_INIT:-}" ]]; then smoke_gradle+=(-I "$MAW_TEST_GRADLE_INIT"); fi
garden_smoke_dir=$(mktemp -d)
trap 'rm -rf "$garden_smoke_dir"' EXIT
mkdir -p "$garden_smoke_dir/server"
cat > "$garden_smoke_dir/test.gradle" <<'GRADLE'
allprojects {
    afterEvaluate {
    minecraft.runs.server {
        workingDirectory new File(System.getProperty('maw.gardenSmokeDir'), 'server')
        mods { maw_alife_addon { source sourceSets.main } }
    }
        def scratch = new File(System.getProperty('maw.gardenSmokeDir'))
        tasks.register('compileSunkenGardenSmoke', JavaCompile) {
            dependsOn tasks.named('classes')
            source = project.fileTree('tests/worldgen') { include 'SunkenGardenSmoke.java' }
            source project.file('tests/equipment/WeaponJournalSmokeAgent.java')
            classpath = project.sourceSets.main.runtimeClasspath
            destinationDirectory = new File(scratch, 'classes')
            options.compilerArgs += ['-proc:none']
        }
        tasks.matching { it.name == 'runServer' }.configureEach {
            jvmArgs "-javaagent:${scratch}/smoke.jar=${scratch}/result.txt"
            systemProperty 'maw.smoke.class', 'SunkenGardenSmoke'
            workingDir new File(scratch, 'server')
        }
    }
}
GRADLE
"${smoke_gradle[@]}" -Dmaw.gardenSmokeDir="$garden_smoke_dir" -I "$garden_smoke_dir/test.gradle" compileSunkenGardenSmoke --offline --console=plain
printf 'Premain-Class: WeaponJournalSmokeAgent\n' > "$garden_smoke_dir/MANIFEST.MF"
jar cfm "$garden_smoke_dir/smoke.jar" "$garden_smoke_dir/MANIFEST.MF" -C "$garden_smoke_dir/classes" .
printf 'eula=true\n' > "$garden_smoke_dir/server/eula.txt"
cat > "$garden_smoke_dir/server/server.properties" <<PROPERTIES
server-ip=127.0.0.1
server-port=0
online-mode=false
level-seed=${MAW_TEST_SEED:-20260101}
generate-structures=true
view-distance=2
simulation-distance=2
spawn-protection=0
max-tick-time=0
PROPERTIES
# Optional: make mineshafts common in this throwaway world so that they overlap the garden.
if [[ -n "${MAW_TEST_MINESHAFTS:-}" ]]; then
    pack="$garden_smoke_dir/server/world/datapacks/mineshafts"
    mkdir -p "$pack/data/minecraft/worldgen/structure_set"
    printf '{"pack":{"pack_format":15,"description":"test"}}\n' > "$pack/pack.mcmeta"
    cat > "$pack/data/minecraft/worldgen/structure_set/mineshafts.json" <<JSON
{"structures":[{"structure":"minecraft:mineshaft","weight":1}],
 "placement":{"type":"minecraft:random_spread","salt":0,"spacing":1,"separation":0,
              "frequency":$MAW_TEST_MINESHAFTS,"frequency_reduction_method":"legacy_type_3"}}
JSON
fi
# Optional: make geodes common around the depth of the garden, so that they reach into it from neighbouring chunks.
if [[ -n "${MAW_TEST_GEODES:-}" ]]; then
    pack="$garden_smoke_dir/server/world/datapacks/geodes"
    mkdir -p "$pack/data/minecraft/worldgen/placed_feature"
    printf '{"pack":{"pack_format":15,"description":"test"}}\n' > "$pack/pack.mcmeta"
    cat > "$pack/data/minecraft/worldgen/placed_feature/amethyst_geode.json" <<JSON
{"feature":"minecraft:amethyst_geode","placement":[
 {"type":"minecraft:rarity_filter","chance":$MAW_TEST_GEODES},{"type":"minecraft:in_square"},
 {"type":"minecraft:height_range","height":{"type":"minecraft:uniform","min_inclusive":{"absolute":0},"max_inclusive":{"absolute":50}}},
 {"type":"minecraft:biome"}]}
JSON
fi
# Kill only this run's server if world generation hangs.
( sleep "${MAW_TEST_TIMEOUT:-300}"; echo "Sunken garden smoke: timed out" >&2; pkill -9 -f "$garden_smoke_dir/smoke.jar" ) &
watchdog=$!
trap 'pkill -P "$watchdog" 2>/dev/null || true; kill "$watchdog" 2>/dev/null || true; rm -rf "$garden_smoke_dir"' EXIT
if ! "${smoke_gradle[@]}" -Dmaw.gardenSmokeDir="$garden_smoke_dir" -I "$garden_smoke_dir/test.gradle" \
    -PdevRunDirectory="$garden_smoke_dir/server" -PsmokeTest runServer --offline -x downloadAssets --console=plain \
    > "$garden_smoke_dir/server.log" 2>&1; then
    tail -80 "$garden_smoke_dir/server.log"
    exit 1
fi
if [[ ! -f "$garden_smoke_dir/result.txt" ]]; then
    tail -80 "$garden_smoke_dir/server.log"
    echo 'Sunken garden smoke: no result from server' >&2
    exit 1
fi
grep -h -o "GARDEN TREES.*" "$garden_smoke_dir/server.log" || true
cat "$garden_smoke_dir/result.txt"
grep -qx PASS "$garden_smoke_dir/result.txt"
