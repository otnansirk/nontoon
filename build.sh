#!/bin/sh
# Local build helper. Uses .tools/jdk (JDK 25, gitignored) when present, else the JAVA_HOME you set.
# Usage: ./build.sh            -> debug APK in output/Nontoon-debug.apk
#        ./build.sh release    -> release APK (signed only if NONTOON_KEYSTORE* env vars are set)
set -e
cd "$(dirname "$0")"
[ -d .tools/jdk ] && export JAVA_HOME="$PWD/.tools/jdk/Contents/Home"
[ -f extractor/build.gradle ] || { echo "extractor/ missing: git submodule update --init"; exit 1; }
TYPE="${1:-debug}"
if [ "$TYPE" = release ]; then TASK=:app:assembleRelease; else TASK=:app:assembleDebug; fi
./gradlew "$TASK" --no-daemon
mkdir -p output
cp "app/build/outputs/apk/$TYPE/"*.apk "output/Nontoon-$TYPE.apk"
echo "output/Nontoon-$TYPE.apk"
