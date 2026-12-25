#!/bin/sh
# A picture of the virtual phone:  tools/shot.sh out.png
A=${ADB:-/opt/android/platform-tools/adb}
$A shell screencap -p /data/local/tmp/s.png && $A pull -q /data/local/tmp/s.png "$1" >/dev/null
