#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
if [ -z "${ANDROID_HOME:-}" ]; then
    if [ -d "$HOME/Library/Android/sdk" ]; then
        ANDROID_HOME="$HOME/Library/Android/sdk"
    else
        ANDROID_HOME="$HOME/Android/Sdk"
    fi
    export ANDROID_HOME
fi
export PATH="$ANDROID_HOME/platform-tools:$PATH"
adb get-state >/dev/null
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n org.greenleaf.reader/.MainActivity
