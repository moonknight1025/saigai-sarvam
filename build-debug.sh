#!/usr/bin/env bash
# Saigai — build the debug APK (Git Bash / macOS / Linux variant).
#
# Why this file exists: if your default `java` is not JDK 17, Gradle 8.11.1 /
# AGP 8.7.3 fails with the unhelpful message "What went wrong: 25.0.1".
# This pins JDK 17 for the build only. Set SAIGAI_JDK to your JDK 17 home.
#
# Usage:  SAIGAI_JDK=/path/to/jdk-17 ./build-debug.sh
#         SAIGAI_JDK=/path/to/jdk-17 ./build-debug.sh clean
set -euo pipefail

JDK="${SAIGAI_JDK:-}"

if [ -z "$JDK" ]; then
  echo "ERROR: SAIGAI_JDK is not set."
  echo "Export it to a JDK 17 home, e.g.:"
  echo "  SAIGAI_JDK=/c/Users/you/tools/jdk-17.0.21.1+2 ./build-debug.sh"
  echo "(Gradle 8.11.1 / AGP 8.7.3 cannot run on JDK 21 or later.)"
  exit 1
fi

if [ ! -x "$JDK/bin/java" ]; then
  echo "ERROR: no JDK found at $JDK"
  echo "Install Temurin 17, or point SAIGAI_JDK at your JDK 17 home."
  exit 1
fi

export JAVA_HOME="$JDK"
cd "$(dirname "$0")"

if [ "${1:-}" = "clean" ]; then
  ./gradlew :app:clean
fi

./gradlew :app:assembleDebug

echo
echo "BUILD OK"
echo
echo "Phone (arm64) APK  : $(pwd)/app/build/outputs/apk/debug/app-arm64-v8a-debug.apk"
echo "Emulator (x86_64)  : $(pwd)/app/build/outputs/apk/debug/app-x86_64-debug.apk"
