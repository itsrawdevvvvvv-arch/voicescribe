#!/bin/bash
# Rebuilds libechotype_whisper.so from whisper.cpp for Android arm64.
# Needs: Android NDK r26b, cmake+ninja from the Android SDK, git.
set -e
NDK=${ANDROID_HOME:?set ANDROID_HOME}/ndk/26.1.10909125
CMAKE=${ANDROID_HOME}/cmake/3.22.1/bin/cmake
NINJA=${ANDROID_HOME}/cmake/3.22.1/bin/ninja
ROOT=$(cd "$(dirname "$0")/.." && pwd)

if [ ! -d "$ROOT/../whisper.cpp" ]; then
  git clone --depth 1 https://github.com/ggml-org/whisper.cpp.git "$ROOT/../whisper.cpp"
fi
W=$ROOT/../whisper.cpp

$CMAKE -S "$W" -B "$W/build-android" -G Ninja -DCMAKE_MAKE_PROGRAM=$NINJA \
  -DCMAKE_TOOLCHAIN_FILE=$NDK/build/cmake/android.toolchain.cmake \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 \
  -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
  -DWHISPER_BUILD_EXAMPLES=OFF -DWHISPER_BUILD_TESTS=OFF -DWHISPER_BUILD_SERVER=OFF \
  -DWHISPER_ALL_WARNINGS=OFF -DGGML_OPENMP=OFF -DGGML_NATIVE=OFF
$NINJA -C "$W/build-android" -j2 whisper

CXX=$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang++
mkdir -p "$ROOT/app/src/main/jniLibs/arm64-v8a"
$CXX -shared -fPIC -O2 -std=c++17 -Wl,-z,max-page-size=16384 -Wl,--gc-sections \
  -o "$ROOT/app/src/main/jniLibs/arm64-v8a/libechotype_whisper.so" "$ROOT/native/whisper_jni.cpp" \
  -I"$W/include" -I"$W/ggml/include" \
  -Wl,--start-group "$W/build-android/src/libwhisper.a" "$W/build-android/ggml/src/libggml.a" \
    "$W/build-android/ggml/src/libggml-cpu.a" "$W/build-android/ggml/src/libggml-base.a" -Wl,--end-group \
  -static-libstdc++ -landroid -llog -lm -ldl
$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip "$ROOT/app/src/main/jniLibs/arm64-v8a/libechotype_whisper.so"
echo "built $ROOT/app/src/main/jniLibs/arm64-v8a/libechotype_whisper.so"
