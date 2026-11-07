#!/usr/bin/env bash
set -euo pipefail

# Android Studio can export ANDROID_PREFS_ROOT next to ANDROID_HOME. AGP 9 treats that combination as
# a hard configuration error, so clear the deprecated variable before any Gradle call.
unset ANDROID_PREFS_ROOT || true

echo "Repository: $(pwd)"

if [ -f "./gradlew" ] && [ -f "./gradle/wrapper/gradle-wrapper.properties" ]; then
  # --no-daemon keeps the build in a single-use process. A Gradle daemon outlives the
  # build on Windows and can hold the agent tool call open after BUILD SUCCESSFUL.
  GRADLE=(./gradlew --no-daemon --console=plain)
  if [ ! -x "./gradlew" ]; then
    # Windows checkouts often lose the executable bit; fall back to invoking the script explicitly.
    GRADLE=(bash ./gradlew --no-daemon --console=plain)
  fi

  echo "Android wrapper found. Running baseline verification."
  "${GRADLE[@]}" --version
  "${GRADLE[@]}" assembleDebug
  echo "Baseline verification passed."
else
  echo "Application stack is not initialized yet."
  echo "Next step: implement the first feature from feature_list.json."
  echo "Expected future commands:"
  echo "  ./gradlew assembleDebug"
  echo "  ./gradlew testDebugUnitTest"
  echo "  ./gradlew connectedDebugAndroidTest"
  echo "This pre-bootstrap result is intentional; no app is expected yet."
fi
