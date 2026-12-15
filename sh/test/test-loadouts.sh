#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
loadout_test_dir=$(mktemp -d)
trap 'rm -rf "$loadout_test_dir"' EXIT
javac -d "$loadout_test_dir" src/main/java/com/example/mawalife/entity/SwordsmanLoadouts.java tests/SwordsmanLoadoutsTest.java
java -cp "$loadout_test_dir" SwordsmanLoadoutsTest
