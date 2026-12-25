#!/bin/sh
# Installs an optimised build on a virtual phone, types on it with real touches, and checks the text that arrives.
#   tools/phone_test.sh install | open | type | <any adb shell command>
# Set ADB if adb is not in /opt/android. The build is signed with the debug key, so use a virtual phone, not your own.
set -eu
cd "$(dirname "$0")/.."
A=${ADB:-/opt/android/platform-tools/adb}; T=${ANDROID_HOME:-/opt/android}/build-tools/36.0.0
case ${1:-type} in
install)
    [ -f ~/.android/debug.keystore ] || keytool -genkeypair -keystore ~/.android/debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -validity 10000 -dname CN=debug
    IN=app/build/outputs/apk/release; "$T/zipalign" -f 4 $IN/app-release-unsigned.apk $IN/test.apk
    "$T/apksigner" sign --ks ~/.android/debug.keystore --ks-pass pass:android $IN/test.apk
    $A install -r $IN/test.apk; $A shell cmd package compile -m speed -f local.clikeyboard
    $A shell ime enable local.clikeyboard/.Keyboard; $A shell ime set local.clikeyboard/.Keyboard ;;
open) $A shell am start -n local.clikeyboard/.Settings ;;
type) # "helko" in the letters' own places; the top of the keys is at $TOP
    TOP=${TOP:-1876}; r1=$((TOP + 67)); r2=$((TOP + 202)); r3=$((TOP + 337)); r4=$((TOP + 472))
    $A shell "input tap 594 $r2; input tap 270 $r1; input tap 918 $r2; input tap 810 $r2; input tap 918 $r1; input tap 480 $r4" ;;
*) $A shell "$@" ;;
esac
