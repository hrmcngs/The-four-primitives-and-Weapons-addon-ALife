#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
demo_report=${1:?Usage: bash sh/export-swordsman-video.sh REPORT_DIRECTORY}
demo_output="$PWD/build/swordsman-recording"
mkdir -p "$demo_output/clips"
demo_scene_one=$(awk '$1=="SCENE" && $2=="1" {split($3,a,"=");print a[2];exit}' "$demo_report/demo-trace.log")
demo_scene_two=$(awk '$1=="SCENE" && $2=="2" {split($3,a,"=");print a[2];exit}' "$demo_report/demo-trace.log")
demo_retreat_end=$(awk '$1=="TRACK" && $2=="scene=2" && $3=="t=360" {split($4,a,"=");print a[2];exit}' "$demo_report/demo-trace.log")
[[ -n "$demo_scene_one" && -n "$demo_scene_two" && -n "$demo_retreat_end" ]]
demo_starts=(0 "$demo_scene_one" "$demo_scene_two")
demo_ends=("$demo_scene_one" "$demo_scene_two" "$demo_retreat_end")
demo_seconds=(18 18 18)
demo_names=(01-dual-wield.mp4 02-terrain-combat.mp4 03-cliff-retreat.mp4)
for demo_index in 0 1 2; do
    demo_start=${demo_starts[$demo_index]}
    demo_end=${demo_ends[$demo_index]}
    demo_duration=${demo_seconds[$demo_index]}
    demo_factor=$(awk -v frames="$((demo_end-demo_start))" -v seconds="$demo_duration" 'BEGIN {if(frames<=0)exit 1; printf "%.10f",seconds*60/frames}')
    /opt/homebrew/bin/ffmpeg -y -hide_banner -loglevel error -i "$demo_report/swordsman-demo.mp4" \
        -vf "trim=start_frame=$demo_start:end_frame=$demo_end,setpts=(PTS-STARTPTS)*$demo_factor,fps=60" \
        -t "$demo_duration" -an -c:v libx264 -preset veryfast -crf 16 -threads 2 -pix_fmt yuv420p -movflags +faststart \
        "$demo_output/clips/${demo_names[$demo_index]}"
done
cat > "$demo_output/clips/concat.txt" <<'CLIPS'
file '01-dual-wield.mp4'
file '02-terrain-combat.mp4'
file '03-cliff-retreat.mp4'
CLIPS
/opt/homebrew/bin/ffmpeg -y -hide_banner -loglevel error -f concat -safe 0 -i "$demo_output/clips/concat.txt" \
    -c copy -movflags +faststart "$demo_output/swordsman-demo.mp4"
printf 'Video exported: %s\n' "$demo_output/swordsman-demo.mp4"
