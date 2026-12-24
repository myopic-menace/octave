#!/usr/bin/env bash
# Starts an emulator the way tools/robot/run.sh does and runs field.py on it.
set -euo pipefail
SDK=$ANDROID_HOME; export PATH=$SDK/platform-tools:$SDK/emulator:$SDK/cmdline-tools/latest/bin:$PATH ANDROID_AVD_HOME=$HOME/.android/avd; mkdir -p "$ANDROID_AVD_HOME"
IMAGE="system-images;android-36;google_apis;x86_64"
for i in 1 2 3; do (yes || true) | sdkmanager --install emulator platform-tools "$IMAGE" > /tmp/sdk.log 2>&1 && break; sleep 10; done
echo no | avdmanager create avd -f -n field -k "$IMAGE" -d pixel_6 > /dev/null
sed -i '/^hw.lcd\|^hw.ramSize\|^hw.cpu.ncore\|^skin\|^disk.dataPartition/d' "$ANDROID_AVD_HOME/field.avd/config.ini"
printf 'hw.lcd.width=720\nhw.lcd.height=1600\nhw.lcd.density=280\nhw.ramSize=4096\nhw.cpu.ncore=3\ndisk.dataPartition.size=8G\nhw.keyboard=yes\n' >> "$ANDROID_AVD_HOME/field.avd/config.ini"
emulator -avd field -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swangle_indirect -camera-back none -camera-front none > /tmp/emulator.log 2>&1 &
timeout 400 bash -c 'adb wait-for-device; until [ "$(adb shell getprop sys.boot_completed | tr -d "\r")" = 1 ]; do sleep 2; done'
adb shell 'settings put global hide_error_dialogs 1; settings put system screen_off_timeout 1800000; settings put secure immersive_mode_confirmations confirmed; svc power stayon true; wm dismiss-keyguard; input keyevent 82'
for p in com.google.android.googlequicksearchbox com.android.vending com.google.android.apps.messaging com.google.android.apps.photos com.google.android.youtube com.google.android.apps.maps com.google.android.adservices.api com.google.android.apps.wellbeing; do adb shell pm disable-user --user 0 $p > /dev/null 2>&1 || true; done
for i in $(seq 30); do [ "$(adb shell cat /proc/loadavg | cut -d. -f1)" -lt 4 ] && break; sleep 3; done
W=$(mktemp -d); BT=$(ls -d "$SDK"/build-tools/3[4-9]* | sort -V | tail -1); JAR=$(ls "$SDK"/platforms/android-3[4-6]/android.jar | sort -V | tail -1)
"$BT/aapt2" link -I "$JAR" --manifest tools/field/eyes/AndroidManifest.xml -o "$W/e.apk"; mkdir "$W/c"; javac -nowarn -source 8 -target 8 -bootclasspath "$JAR" -d "$W/c" tools/field/eyes/Eyes.java
"$BT/d8" --lib "$JAR" --min-api 34 --output "$W" $(find "$W/c" -name '*.class'); (cd "$W" && zip -q e.apk classes.dex); "$BT/zipalign" -f 4 "$W/e.apk" "$W/a.apk"
keytool -genkeypair -keystore "$W/k" -storepass fields -alias f -keyalg RSA -dname CN=f -validity 30 2>/dev/null; "$BT/apksigner" sign --ks "$W/k" --ks-pass pass:fields "$W/a.apk"; adb install -r "$W/a.apk"
python3 tools/field/field.py "$1" || true
echo "::group::packed"; tar cz field-out | base64 -w 3000 | sed 's/^/field-pack:/'; echo "::endgroup::"
