#!/usr/bin/env bash
set -euo pipefail

echo "Repository: $(pwd)"
echo "Harness status: pre-bootstrap"

if [ -x "./gradlew" ]; then
  echo "Android wrapper found. Running baseline verification."
  ./gradlew --version
  ./gradlew assembleDebug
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