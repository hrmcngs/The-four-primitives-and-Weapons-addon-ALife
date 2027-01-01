#!/usr/bin/env bash
# 一人でマルチプレイを体験する。使い捨てのサーバーにボットが入り、橋渡しの剣で瞬間移動して回る。
# ゲームを起動すると自動でそのサーバーに入り、橋の上に立つ。ゲームを閉じると全部片付く。
#   sh/play-with-bots.sh            ボット2人
#   BOTS=3 sh/play-with-bots.sh     ボット3人
# 後ろに付けた引数は runClient に渡る（例: -PfocusWindow）。
set -euo pipefail
cd "$(dirname "$0")/.."
play_dir=$(mktemp -d)
cleanup() {
    pkill -f "$play_dir/bots.jar" 2>/dev/null || true
    wait 2>/dev/null || true
    rm -rf "$play_dir"
}
trap cleanup EXIT
echo 'サーバーを準備しています（1分ほど）…'
bash sh/bot-server.sh "$play_dir" 0 "${BOTS:-2}" > "$play_dir/server.log" 2>&1 &
server=$!
until grep -q 'BOTS READY' "$play_dir/server.log" 2>/dev/null; do
    if ! kill -0 "$server" 2>/dev/null; then
        tail -60 "$play_dir/server.log"
        if [[ -f "$play_dir/result.txt" ]]; then cat "$play_dir/result.txt"; fi
        exit 1
    fi
    sleep 1
done
port=$(grep -o 'BOTS READY [0-9]*' "$play_dir/server.log" | head -1 | grep -o '[0-9]*$')
echo "ゲームを起動します（127.0.0.1:${port}）"
printf 'Premain-Class: JoinAgent\n' > "$play_dir/JOIN.MF"
jar cfm "$play_dir/join.jar" "$play_dir/JOIN.MF" -C "$play_dir/classes" .
cat > "$play_dir/join.gradle" <<'GRADLE'
allprojects {
    afterEvaluate {
        tasks.matching { it.name == 'runClient' }.configureEach {
            jvmArgs "-javaagent:${System.getProperty('maw.joinAgent')}"
            args '--quickPlayMultiplayer', System.getProperty('maw.joinServer')
        }
    }
}
GRADLE
play_gradle=(./gradlew)
if [[ -n "${MAW_TEST_GRADLE_INIT:-}" ]]; then play_gradle+=(-I "$MAW_TEST_GRADLE_INIT"); fi
# サーバーが本体MODの jar を使っている間は差し替えない。
"${play_gradle[@]}" -Dmaw.joinServer="127.0.0.1:$port" -Dmaw.joinAgent="$play_dir/join.jar" -I "$play_dir/join.gradle" runClient -PskipMawBuild "$@"
