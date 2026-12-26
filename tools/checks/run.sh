#!/usr/bin/env bash
# Runs the tests in test/device on Robolectric's Android: every screen in several sizes, files, playing, the widget.
# Needs Java 17 or later, Maven, and the tools from tools/toolchain.sh in $TC. Takes about five minutes.
#   TC=/tmp/tc tools/checks/run.sh [test ...]      for example ScreensTest#home 'LooksTest$Large'
set -euo pipefail
export LC_ALL=C.UTF-8 # song names in every script
cd "$(dirname "$0")/../.."
REPO=$PWD; OUT=${OUT:-$REPO/build/checks}; W=$OUT/work
fetch() { # what the tests need beside the app, once
  local V R=$TC/robolectric A=$TC/androidx
  mkdir -p "$R"
  for V in 14-robolectric-10818077-i7 15-robolectric-12650502-i7; do # Android itself; the second one draws
    local J=android-all-instrumented-$V.jar
    [ -f "$R/$J" ] || { curl -sfL --retry 3 -o "$R/$J.part" "https://maven-central.storage-download.googleapis.com/maven2/org/robolectric/android-all-instrumented/$V/$J" && mv "$R/$J.part" "$R/$J"; }
  done
  [ -d "$A" ] && return 0
  local G; G=$(mktemp -d); git -C "$G" init -q; git -C "$G" remote add origin https://github.com/android/android-test
  git -C "$G" sparse-checkout set runner/monitor/java espresso/idling_resource/java
  git -C "$G" fetch -q --depth 1 --filter=blob:none origin d32bb14109c3a7dcff24166dbdbe5c13acd0825e && git -C "$G" checkout -q FETCH_HEAD
  mkdir -p "$A.new"; cp -r "$G"/runner/monitor/java/* "$G"/espresso/idling_resource/java/* "$A.new/"
  for f in MonitoringInstrumentation FileTestStorage AndroidXTracer ExposedInstrumentationApi InstrumentationConnection DefaultInterceptingActivityFactory PlatformTestStorageRegistry Tracing; do find "$A.new" -name "$f.java" -delete; done
  find "$A.new" -type f ! -name '*.java' -delete
  mkdir -p "$A.new/androidx/annotation" "$A.new/androidx/tracing"
  local N="$A.new/androidx/annotation" H='package androidx.annotation; import java.lang.annotation.*; @Retention(RetentionPolicy.CLASS) public @interface'
  echo "$H NonNull {}" > "$N/NonNull.java"; echo "$H Nullable {}" > "$N/Nullable.java"
  echo "$H VisibleForTesting { int PRIVATE = 2; int PACKAGE_PRIVATE = 3; int PROTECTED = 4; int NONE = 5; int otherwise() default PRIVATE; }" > "$N/VisibleForTesting.java"
  echo "$H RestrictTo { Scope[] value(); enum Scope { LIBRARY, LIBRARY_GROUP, LIBRARY_GROUP_PREFIX, GROUP_ID, TESTS, SUBCLASSES } }" > "$N/RestrictTo.java"
  echo 'package androidx.tracing; public final class Trace { public static void beginSection(String s) {} public static void endSection() {} public static boolean isEnabled() { return false; } public static void beginAsyncSection(String s, int c) {} public static void endAsyncSection(String s, int c) {} }' > "$A.new/androidx/tracing/Trace.java"
  rm -rf "$G"; mv "$A.new" "$A"
}
fetch
rm -rf "$OUT"; mkdir -p "$W/src/test/java/com/ev" "$W/src/test/resources/com/android/tools" "$OUT/pictures" "$OUT/gen"
export LD_LIBRARY_PATH=$TC/bt/linux-x86/lib64
A=$TC/aapt/aapt2/bin/Linux/aapt2
"$A" compile --dir res -o "$OUT/res.zip"
"$A" link -o "$OUT/base.apk" -I "$TC/aj/android-34/android.jar" --java "$OUT/gen" --manifest AndroidManifest.xml "$OUT/res.zip"
cp tools/checks/pom.xml "$W/"
cp -r "$TC/androidx/." "$W/src/test/java/"
cp -r src/com/ev/octave "$W/src/test/java/com/ev/"
cp "$OUT/gen/com/ev/octave/R.java" test/device/*.java "$W/src/test/java/com/ev/octave/"
echo "android_resource_apk=$OUT/base.apk" > "$W/src/test/resources/com/android/tools/test_config.properties"
java tools/checks/Pictures.java "$OUT/covers"
cd "$W"
M="mvn -q -B -Dandroid.jar=$TC/aj/android-36/android.jar -Drobolectric.jars=$TC/robolectric"
$M test-compile
[ $# -gt 0 ] || set -- PlayerServiceTest,OpenedTest,WidgetTest ScreensTest FilesTest,EverydayTest MixTest,'MixTest$Large' 'MixTest$Largest,MixTest$Small' 'LooksTest$Large' 'LooksTest$Largest' 'LooksTest$Small' 'LooksTest$LargeFiles' RandomTest
one() { # name of a test, or several with commas
  local log="$OUT/$(tr -c 'A-Za-z0-9\n' _ <<< "$1").txt"
  if $M surefire:test -Dtest="$1" -DtempDir="sf$RANDOM" -Dsurefire.reportNameSuffix=x -DargLine="-Xmx1500m -Dshots=$OUT/pictures -Dcovers=$OUT/covers -Dfonts=$REPO/assets/fonts ${ARGS:-}" > "$log" 2>&1; then echo "passed  $1"
  else echo "FAILED  $1"; grep -E '^\[ERROR\]  |AssertionError|^  - ' "$log" | head -60; return 1; fi
}
bad=0; running=0
for t in "$@"; do one "$t" & running=$((running + 1)); if [ $running -ge "${JOBS:-3}" ]; then wait -n || bad=1; running=$((running - 1)); fi; done
while [ $running -gt 0 ]; do wait -n || bad=1; running=$((running - 1)); done
exit $bad
