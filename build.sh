#!/usr/bin/env bash
# Build the installable Forge addon JAR from any working directory.
set -euo pipefail
addon_build_root="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$addon_build_root"
addon_build_args=()
addon_fetch_args=()
addon_build_tasks=(build reobfJar)
for arg in "$@"; do
    case "$arg" in
        -h|--help)
            printf '%s\n' 'Usage: bash build.sh [--offline] [--clean] [Gradle options]' \
                'Output: build/libs/ (installable Forge JAR)' \
                '  --offline  Use cached dependencies and local main-mod sources/JAR.' \
                '  --clean    Remove previous build output before building.' \
                '  -PmodVersion=2.0.0  Use this version (default: one above the newest CurseForge file).' \
                '  -PjarName=my-addon  Use this JAR file name.'
            exit 0
            ;;
        --clean) addon_build_tasks=(clean build reobfJar) ;;
        -o|--offline) addon_fetch_args=(--offline); addon_build_args+=(--offline) ;;
        *) addon_build_args+=("$arg") ;;
    esac
done
bash scripts/fetch-maw-jar.sh ${addon_fetch_args[@]+"${addon_fetch_args[@]}"}
bash ./gradlew "${addon_build_tasks[@]}" ${addon_build_args[@]+"${addon_build_args[@]}"}
printf '\nBuild complete. Install the addon JAR from:\n'
# 前のバージョンのJARも残っているので、いま作ったもの（いちばん新しいもの）だけを示す。
addon_build_latest=
for addon_build_jar in "$addon_build_root"/build/libs/*.jar; do
    [[ -f "$addon_build_jar" ]] || continue
    case "$addon_build_jar" in *-sources.jar|*-javadoc.jar|*-dev.jar) continue ;; esac
    if [[ -z "$addon_build_latest" || "$addon_build_jar" -nt "$addon_build_latest" ]]; then addon_build_latest="$addon_build_jar"; fi
done
if [[ -n "$addon_build_latest" ]]; then
    printf '  %s\n' "$addon_build_latest"
else
    printf 'No installable JAR was generated.\n' >&2
    exit 1
fi
