#!/usr/bin/env bash
# Builds KhitKrub for Android: Rust engine (UniFFI) + Kotlin/Compose app → dist/*.apk
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$HOME/android/env.sh"
export ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
cd "$ROOT/engine"
cargo test -p khitkrub-ffi
cargo build --release -p khitkrub-ffi --lib
cargo run -q -p khitkrub-ffi --features cli --bin uniffi-bindgen -- generate \
  --library target/release/libkhitkrub_ffi.so --language kotlin --out-dir "$ROOT/android/app/src/main/kotlin" --no-format
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -P 30 -o "$ROOT/android/app/src/main/jniLibs" build --release -p khitkrub-ffi --lib
cd "$ROOT/android" && ./gradlew assembleRelease --console=plain
mkdir -p "$ROOT/dist"
V="$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)"
rm -f "$ROOT/dist"/KhitKrub-*.apk
for abi in arm64-v8a armeabi-v7a x86_64 universal; do
  cp "app/build/outputs/apk/release/app-$abi-release.apk" "$ROOT/dist/KhitKrub-$V-$abi.apk"
done
"$ANDROID_HOME/build-tools/34.0.0/apksigner" verify "$ROOT/dist/KhitKrub-$V-arm64-v8a.apk"
(cd "$ROOT/dist" && sha256sum *.apk > SHA256SUMS.txt)
echo "APK: $ROOT/dist"
