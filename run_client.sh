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

# --- 本体MOD jar を更新 --------------------------------------------------
if [ -n "$OFFLINE" ]; then
    echo "==> --offline: 外部更新をスキップ。手元の jar / Gradleキャッシュを使用します"
elif [ -x "${MAW_DIR:-}/gradlew" ]; then
    echo "==> ローカルの本体MODをビルド: $MAW_DIR"
    MAW_DIR="$MAW_DIR" bash scripts/fetch-maw-jar.sh --force
elif [ -x "$(dirname "$ADDON_DIR")/The-four-primitives-and-Weapons/gradlew" ]; then
    local_maw="$(dirname "$ADDON_DIR")/The-four-primitives-and-Weapons"
    echo "==> ローカルの本体MODをビルド: $local_maw"
    MAW_DIR="$local_maw" bash scripts/fetch-maw-jar.sh --force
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

if [ ! -f "$MAW_JAR" ]; then
    echo "[error] 本体MOD jar がありません: $MAW_JAR" >&2
    echo "        オンライン環境で ./run_client.sh を実行して jar を取得してください。" >&2
    exit 1
fi

if [ -n "$OFFLINE" ]; then
    MC_CP_FILE="build/classpath/runClient_minecraftClasspath.txt"
    FORGE_JAR="$HOME/.gradle/caches/forge_gradle/minecraft_user_repo/net/minecraftforge/forge/1.20.1-47.1.0_mapped_official_1.20.1/forge-1.20.1-47.1.0_mapped_official_1.20.1-recomp.jar"
    ASSETS_DIR="$HOME/.gradle/caches/forge_gradle/assets"
    MAPPINGS_FILE="build/createSrgToMcp/output.srg"

    for required in "$MC_CP_FILE" "$FORGE_JAR" "$ASSETS_DIR/indexes/5.json" "$MAPPINGS_FILE"; do
        if [ ! -e "$required" ]; then
            echo "[error] オフライン起動用キャッシュがありません: $required" >&2
            echo "        一度オンラインで ./run_client.sh を実行してください。" >&2
            exit 1
        fi
    done

    # ForgeGradleのファイルは1行1パス。javac/java用に ':' 区切りへ変換する。
    MC_CP="$(paste -sd ':' "$MC_CP_FILE")"
    MOD_CP="$FORGE_JAR"
    while IFS= read -r jar; do MOD_CP="$MOD_CP:$jar"; done < <(
        find "$HOME/.gradle/caches/forge_gradle/deobf_dependencies" -type f -name '*.jar' 2>/dev/null |
            grep -E '/(curios|jei|the_four_primitives_and_weapons)/' |
            grep -v -- '-sources.jar$' | sort -u
    )

    echo "==> addon をオフラインコンパイル"
    mkdir -p build/classes/java/main
    find src/main/java -name '*.java' -print0 |
        xargs -0 javac -encoding UTF-8 -source 17 -target 17 \
            -cp "$MC_CP:$MOD_CP" -d build/classes/java/main
    cp -R src/main/resources/. build/classes/java/main/
    # Gradle processResources が通常展開するプレースホルダーを直接起動時にも反映。
    sed -i.bak 's/${mc_version}/1.20.1/g' build/classes/java/main/META-INF/mods.toml
    rm -f build/classes/java/main/META-INF/mods.toml.bak

    MODULE_CP=""
    while IFS= read -r jar; do
        case "$(basename "$jar")" in
            bootstraplauncher-*.jar|securejarhandler-*.jar|asm-commons-9.5.jar|asm-util-9.5.jar|asm-analysis-9.5.jar|asm-tree-9.5.jar|asm-9.5.jar|JarJarFileSystems-*.jar)
                MODULE_CP="${MODULE_CP:+$MODULE_CP:}$jar" ;;
        esac
    done < <(tr ':' '\n' < "$MC_CP_FILE")

    export MOD_CLASSES="maw_alife_addon%%$ADDON_DIR/build/classes/java/main"
    export MCP_MAPPINGS="$ADDON_DIR/$MAPPINGS_FILE"
    JAVA_PLATFORM_ARGS=()
    if [ "$(uname -s)" = "Darwin" ]; then
        JAVA_PLATFORM_ARGS=(-XstartOnFirstThread)
    fi
    cd "$ADDON_DIR/run"
    echo "==> Forge client を完全オフライン起動"
    exec java "${JAVA_PLATFORM_ARGS[@]}" -Xmx3G \
        -Djava.net.preferIPv6Addresses=system \
        -DlegacyClassPath.file="$ADDON_DIR/$MC_CP_FILE" \
        -DignoreList=bootstraplauncher,securejarhandler,asm-commons,asm-util,asm-analysis,asm-tree,asm,JarJarFileSystems,client-extra,fmlcore,javafmllanguage,lowcodelanguage,mclanguage,forge- \
        -DmergeModules=jna-5.10.0.jar,jna-platform-5.10.0.jar \
        -Dmixin.env.remapRefMap=true \
        -Dmixin.env.refMapRemappingFile="$ADDON_DIR/$MAPPINGS_FILE" \
        -p "$MODULE_CP" --add-modules ALL-MODULE-PATH \
        --add-opens java.base/java.util.jar=cpw.mods.securejarhandler \
        --add-opens java.base/java.lang.invoke=cpw.mods.securejarhandler \
        --add-exports java.base/sun.security.util=cpw.mods.securejarhandler \
        --add-exports jdk.naming.dns/com.sun.jndi.dns=java.naming \
        -cp "$MC_CP:$MOD_CP" cpw.mods.bootstraplauncher.BootstrapLauncher \
        --launchTarget forgeclientuserdev --version MOD_DEV --assetIndex 5 \
        --assetsDir "$ASSETS_DIR" --gameDir . --fml.forgeVersion 47.1.0 \
        --fml.mcVersion 1.20.1 --fml.forgeGroup net.minecraftforge \
        --fml.mcpVersion 20230612.114412 "${GRADLE_ARGS[@]}"
fi

# ForgeGradle 6 の仮想 MinecraftRepo/MCPRepo は、Gradle の --offline が付くと
# 生成済みMinecraft成果物まで「未キャッシュ」と誤判定する。そのため、この
# スクリプトの --offline は外部更新を止める用途に限定し、Gradleへは渡さない。
# 一度セットアップ済みならローカルキャッシュだけで起動できる。
echo "==> addon runClient ${GRADLE_ARGS[*]}"
exec ./gradlew runClient "${GRADLE_ARGS[@]}" $COMMON_FLAGS
