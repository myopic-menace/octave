#!/usr/bin/env bash
# Puts a few made-up songs on the phone, one of them with lyrics. others/ has files to open from another app: a sound too
# short for the library, and a playlist.
set -euo pipefail
cd "$(dirname "$0")"
adb shell mkdir -p /sdcard/Music/HQ/Live
for f in songs/*; do case "$f" in *flac) d=HQ/Live;; *Kite*|*First*) d=HQ;; *) d=.;; esac; adb push -q "$f" "/sdcard/Music/$d/" > /dev/null; done
for f in others/*; do adb push -q "$f" /sdcard/Download/ > /dev/null; done
adb shell content call --uri content://media --method scan_volume --arg external_primary > /dev/null
