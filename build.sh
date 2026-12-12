#!/bin/sh
# Rebuilds the app and installs it on the phone connected by USB.
set -e
export JAVA_HOME="$HOME/.local/opt/jdk17"
export ANDROID_HOME="$HOME/.local/opt/android-sdk"
cd "$(dirname "$0")"
"$HOME/.local/opt/gradle-8.9/bin/gradle" assembleDebug "$@"
"$ANDROID_HOME/platform-tools/adb" install -r app/build/outputs/apk/debug/app-debug.apk