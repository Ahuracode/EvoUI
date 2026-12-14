#!/usr/bin/env bash
# Build the Rust village core (rust/evoui-jni) for Android and drop the
# .so files into app/src/main/jniLibs/<abi>/ where AGP packages them.
#
# Requires: rustup + cargo-ndk (`cargo install cargo-ndk`) and an Android
# NDK (ANDROID_NDK_HOME or ANDROID_HOME/ndk/<version>).
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
    for candidate in "${ANDROID_HOME:-}"/ndk/* "$HOME/Android/Sdk/ndk"/*; do
        if [ -d "$candidate" ]; then
            ANDROID_NDK_HOME="$candidate"
            break
        fi
    done
fi
: "${ANDROID_NDK_HOME:?Android NDK not found; set ANDROID_NDK_HOME}"
export ANDROID_NDK_HOME

rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android

mkdir -p app/src/main/jniLibs
# cargo-ndk resolves the manifest from the current directory, so run it
# from inside the Rust workspace.
(cd rust && cargo ndk \
    -t arm64-v8a -t armeabi-v7a -t x86_64 \
    -o ../app/src/main/jniLibs \
    build --release -p evoui-jni)

echo "Native libraries:"
find app/src/main/jniLibs -name '*.so' -exec ls -lh {} \;
