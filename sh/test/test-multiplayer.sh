#!/usr/bin/env bash
# 一人でマルチプレイを確認する。4人のボットが本物の通信でサーバーに入り、橋渡しの剣を同時に使う。
# ウィンドウは開かない。既存のワールドやアカウントは使わない。
set -euo pipefail
cd "$(dirname "$0")/../.."
multi_dir=$(mktemp -d)
trap 'rm -rf "$multi_dir"' EXIT
( sleep "${MAW_TEST_TIMEOUT:-300}"; echo 'Multiplayer test: timed out' >&2; pkill -9 -f "$multi_dir/bots.jar" ) &
watchdog=$!
trap 'pkill -P "$watchdog" 2>/dev/null || true; kill "$watchdog" 2>/dev/null || true; rm -rf "$multi_dir"' EXIT
if [[ -n "${MAW_TEST_LOG:-}" ]]; then trap 'cp "$multi_dir/server.log" "$MAW_TEST_LOG" 2>/dev/null; pkill -P "$watchdog" 2>/dev/null || true; kill "$watchdog" 2>/dev/null || true; rm -rf "$multi_dir"' EXIT; fi
if ! bash sh/bot-server.sh "$multi_dir" 0 0 > "$multi_dir/server.log" 2>&1 || [[ ! -f "$multi_dir/result.txt" ]]; then
    tail -80 "$multi_dir/server.log"
    if [[ -f "$multi_dir/result.txt" ]]; then cat "$multi_dir/result.txt"; fi
    exit 1
fi
grep -h -o 'MULTI ok.*' "$multi_dir/server.log" || true
cat "$multi_dir/result.txt"
grep -qx PASS "$multi_dir/result.txt"
