#!/bin/bash
# Gets the real kanji engine running on this computer, so that EngineTest can use it without a virtual phone.
#   tools/engine.sh, then ./gradlew :app:testDebugUnitTest --tests '*EngineTest'
# Needs Linux on x86_64, gcc, a JDK, Python 3, curl, unzip and debugfs (e2fsprogs). It downloads 650 MB once, and keeps 4 MB of it in
# build/engine. The engine in phone/lib is built for Android, so it needs Android's C library, and that comes from Google's Android 11 image.
set -euo pipefail
cd "$(dirname "$0")/.."; HERE=$PWD; OUT=$HERE/build/engine
IMAGE=https://dl.google.com/android/repository/sys-img/android/x86_64-30_r11.zip
SUM=8d591034a4244a920d7a3ec274bb1734dd6474a3d8c11d0fce902010db3a13aa
mkdir -p "$OUT"
if [ ! -f "$OUT/linker64" ]; then
  T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; cd "$T"
  curl -fsSL --retry 3 -o image.zip "$IMAGE"
  echo "$SUM  image.zip" | sha256sum -c --quiet
  unzip -q image.zip x86_64/system.img; rm image.zip
  python3 -I "$HERE/tools/engine/system.py" x86_64/system.img system.ext4; rm x86_64/system.img
  debugfs -R 'dump /system/apex/com.android.runtime.apex runtime.zip' system.ext4 2> /dev/null
  unzip -q runtime.zip apex_payload.img
  mkdir got
  for F in lib64/bionic/libc.so lib64/bionic/libm.so lib64/bionic/libdl.so bin/linker64; do debugfs -R "dump /$F got/${F##*/}" apex_payload.img 2> /dev/null; done
  for F in liblog.so libc++.so; do debugfs -R "dump /system/lib64/$F got/$F" system.ext4 2> /dev/null; done
  # debugfs says nothing when a file is missing.
  for F in libc.so libm.so libdl.so liblog.so libc++.so linker64; do [ -s "got/$F" ] || { echo "$F is not in the image"; exit 1; }; done
  chmod +x got/linker64; mv got/*.so "$OUT/"; mv got/linker64 "$OUT/"; cd "$HERE"
fi
JAVA=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
gcc -O1 -Wall -fPIE -pie -nostdlib -fno-builtin -fno-stack-protector -U_FORTIFY_SOURCE -I"$JAVA/include" -I"$JAVA/include/linux" \
  tools/engine/loader.c -o "$OUT/loader" -Wl,--allow-shlib-undefined "$OUT/libc.so" "$OUT/libdl.so"
echo "The engine is ready in build/engine."
