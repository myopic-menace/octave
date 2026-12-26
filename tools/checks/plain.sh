#!/usr/bin/env bash
# The tests that need no Android (test/*.java). With ffmpeg here, TagsTest also changes real sound files and puts them back.
set -euo pipefail
cd "$(dirname "$0")/../.."
S=src/com/ev/octave; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
javac -nowarn -encoding UTF-8 -d "$T/c" $S/{PlayQueue,Track,Groups,Lyrics,Loudness,Tone,Spectrum,EarTest,Smart,Headset,Sony,Bose,Names,Tags,Match,Twins,PlayList,Feel,Pulse,Step,Alike,Sung,Editions,Singers}.java test/*.java
ARGS=()
if command -v ffmpeg > /dev/null; then
  mkdir "$T/songs"
  for e in mp3 flac ogg opus m4a; do
    case $e in mp3) k=libmp3lame ;; flac) k=flac ;; ogg) k=libvorbis ;; opus) k=libopus ;; m4a) k=aac ;; esac
    ffmpeg -v error -f lavfi -i "sine=frequency=330:duration=4" -ar 48000 -c:a $k -metadata title=Tone -metadata artist=Nobody "$T/songs/tone.$e"
  done
  ffmpeg -v error -f lavfi -i "color=c=teal:s=300x300" -frames:v 1 "$T/cover.jpg"
  ARGS=("$T/songs" "$T/cover.jpg")
fi
bad=0
for f in test/*.java; do
  t=$(basename "$f" .java); a=(); [ "$t" = TagsTest ] && a=("${ARGS[@]}")
  if java -cp "$T/c" "com.ev.octave.$t" "${a[@]}" > "$T/log" 2>&1; then echo "passed  $t"; else echo "FAILED  $t"; head -20 "$T/log"; bad=1; fi
done
exit $bad
