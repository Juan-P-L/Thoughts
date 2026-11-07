#!/usr/bin/env bash
# Agent-safe Gradle entry point.
#
# On Windows a Gradle daemon is a descendant of the shell that starts it and
# outlives the build. Some agent harnesses keep the tool call open until every
# descendant exits, so the build prints BUILD SUCCESSFUL but the call never
# returns. A single-use process removes that failure mode. Interactive IDE
# builds keep using the daemon; only agents go through this wrapper.
#
# Usage, from the repository root, redirecting output yourself:
#   bash scripts/gw.sh :app:testDebugUnitTest > /tmp/unit.log 2>&1
#   tail -n 20 /tmp/unit.log
set -euo pipefail

# AGP 9 treats ANDROID_PREFS_ROOT together with ANDROID_HOME as a hard error and
# Android Studio exports both. Same guard as init.sh.
unset ANDROID_PREFS_ROOT || true

if [ ! -f ./gradlew ]; then
  echo "scripts/gw.sh: run from the repository root (./gradlew not found)." >&2
  exit 1
fi

GRADLE=(./gradlew)
if [ ! -x ./gradlew ]; then
  # Windows checkouts often lose the executable bit.
  GRADLE=(bash ./gradlew)
fi

exec "${GRADLE[@]}" --no-daemon --console=plain "$@"
