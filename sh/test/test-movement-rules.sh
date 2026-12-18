#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
terrain_test_dir=$(mktemp -d)
trap 'rm -rf "$terrain_test_dir"' EXIT
javac -d "$terrain_test_dir" src/main/java/com/example/mawalife/entity/ai/LispProgram.java tests/movement/MovementDisciplineTest.java
java -cp "$terrain_test_dir" com.example.mawalife.entity.ai.MovementDisciplineTest src/main/resources/assets/maw_alife_addon/ai/swordsman-movement.lisp
