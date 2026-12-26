#!/bin/sh
# Builds the Mozc engine from Google's source, and puts it in this project. It takes about half an hour, and 15 GB.
#   tools/build_mozc.sh folder-for-the-source [arm64|x86_64]
# Needs Linux, git, Python 3.12 or newer, and bazelisk or bazel. arm64 is for phones; x86_64 is for a virtual phone.
set -eu
HERE=$(cd "$(dirname "$0")/.." && pwd); COMMIT=3ad5dc3; CPU=${2:-arm64}
case $CPU in arm64) OUTDIR=app/src/main/jniLibs/arm64-v8a ;; x86_64) OUTDIR=phone/lib/x86_64 ;; *) echo "arm64 or x86_64"; exit 1 ;; esac
[ -d "$1/.git" ] || git clone https://github.com/google/mozc "$1"
cd "$1/src"; git checkout -q "$COMMIT"
[ -d third_party/ndk ] || python3 build_tools/update_deps.py
B=$(command -v bazelisk || command -v bazel)
$B build --config oss_android --config release_build //data_manager/oss:mozc_dataset_for_oss "//android/jni:mozc.$CPU"
OUT=$($B cquery --config oss_android --config release_build --output=files "//android/jni:mozc.$CPU" 2>/dev/null | tail -1)
mkdir -p "$HERE/$OUTDIR"
third_party/ndk/android-ndk-*/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip -o "$HERE/$OUTDIR/libmozc.so" "$OUT"
cp -f bazel-bin/data_manager/oss/mozc.data "$HERE/app/src/main/assets/mozc.data"
