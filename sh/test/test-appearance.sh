#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
appearance_test_dir=$(mktemp -d)
trap 'rm -rf "$appearance_test_dir"' EXIT
javac -d "$appearance_test_dir" \
    src/main/java/com/example/mawalife/entity/SwordsmanAppearance.java \
    tests/SwordsmanAppearanceTest.java
java -Djava.awt.headless=true -cp "$appearance_test_dir" SwordsmanAppearanceTest \
    src/main/resources/assets/maw_alife_addon/textures/entity/wandering_swordsman.png \
    art/skins/reference-skin.png
