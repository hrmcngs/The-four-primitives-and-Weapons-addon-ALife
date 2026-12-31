#!/bin/bash
# ローカルの本体MODソースを優先してjarを更新してから addon の runClient を実行する。
#
# 本体MODソースがアドオンの隣、$MAW_DIR、または標準配置にある場合は、
# そのローカル変更を固定の 1.20.1-test バージョンでビルドしてjarへ取り込む。
# ソースが無い場合だけoriginのjarを使う。
# 本体MOD jar はこのリポジトリに
#   libs/local/the_four_primitives_and_weapons/1.20.1-test/the_four_primitives_and_weapons-1.20.1-test.jar
# としてコミットされている。このスクリプトは git fetch でその jar ファイル "だけ" を
# origin の最新版で上書きする（addon のソースコードには一切触れない）。
# 本体MOD のクローンやビルドはしないので軽い。
#
# 使い方:
#   ./run_client.sh                  jar を最新化してから実行
#   ./run_client.sh --offline        外部更新をせず、手元の jar / Gradleキャッシュで実行
#   ./run_client.sh -o               同上
set -e

ADDON_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$ADDON_DIR"
[ -x ./gradlew ] || chmod +x ./gradlew 2>/dev/null || true

COMMON_FLAGS="-Dnet.minecraftforge.gradle.check.certs=false"
MAW_JAR="libs/local/the_four_primitives_and_weapons/1.20.1-test/the_four_primitives_and_weapons-1.20.1-test.jar"

GRADLE_ARGS=()
OFFLINE=""
for arg in "$@"; do
    case "$arg" in
        -o|--offline) OFFLINE=1 ;;
        *)            GRADLE_ARGS+=("$arg") ;;
    esac
done

# --- 本体MODソースの場所 ------------------------------------------------
# ソースがあれば、build.gradle が runClient の前にそこからビルドする。
MAW_SOURCE=""
for dir in "${MAW_DIR:-}" "$HOME/The-four-primitives-and-Weapons" "$(dirname "$ADDON_DIR")/The-four-primitives-and-Weapons"; do
    if [ -n "$dir" ] && [ -x "$dir/gradlew" ]; then MAW_SOURCE="$dir"; break; fi
done

# --- 本体MOD jar を更新 --------------------------------------------------
if [ -n "$MAW_SOURCE" ]; then
    echo "==> ローカルの本体MODソースを使用: $MAW_SOURCE"
    GRADLE_ARGS+=("-PmawSourceProject=$MAW_SOURCE")
elif [ -n "$OFFLINE" ]; then
    echo "==> --offline: 外部更新をスキップ。手元の jar / Gradleキャッシュを使用します"
elif ! git rev-parse --git-dir >/dev/null 2>&1; then
    echo "==> git 管理下でないため jar 更新をスキップ。手元の jar を使用します"
else
    upstream="$(git rev-parse --abbrev-ref --symbolic-full-name '@{u}' 2>/dev/null || true)"
    [ -n "$upstream" ] || upstream="origin/main"
    echo "==> 本体MOD jar を $upstream から強制取得"
    if git fetch --quiet origin 2>/dev/null && git cat-file -e "$upstream:$MAW_JAR" 2>/dev/null; then
        tmp="$(mktemp)"
        if git show "$upstream:$MAW_JAR" > "$tmp" 2>/dev/null; then
            mv "$tmp" "$MAW_JAR"
            echo "    更新完了: $MAW_JAR"
        else
            rm -f "$tmp"
            echo "[warn] jar の取り出しに失敗。手元の jar を使用します"
        fi
    else
        echo "[warn] jar を取得できません（オフライン / origin に jar 無し）。手元の jar を使用します"
    fi
fi

if [ -z "$MAW_SOURCE" ] && [ ! -f "$MAW_JAR" ]; then
    echo "[error] 本体MOD jar がありません: $MAW_JAR" >&2
    echo "        オンライン環境で ./run_client.sh を実行して jar を取得してください。" >&2
    exit 1
fi

if [ -n "$OFFLINE" ]; then
    GRADLE_ARGS+=(--offline)
fi

echo "==> addon runClient ${GRADLE_ARGS[*]}"
exec ./gradlew runClient "${GRADLE_ARGS[@]}" $COMMON_FLAGS
