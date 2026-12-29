#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
BUILD_ROOT="${LLAMA_BUILD_ROOT:-/tmp/llama-cpp-android-build}"
SRC_DIR="$BUILD_ROOT/src"
OUT_JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
LLAMA_REPO="${LLAMA_REPO:-https://github.com/ggml-org/llama.cpp.git}"

NDK="${ANDROID_NDK_HOME:-${HOME}/Library/Android/sdk/ndk/27.3.13750724}"
if [[ ! -d "$NDK" ]]; then
  # Pick newest installed NDK if default version is missing
  NDK="$(ls -d "${HOME}/Library/Android/sdk/ndk/"* 2>/dev/null | sort -V | tail -n 1 || true)"
fi
if [[ -z "$NDK" || ! -f "$NDK/build/cmake/android.toolchain.cmake" ]]; then
  echo "ERROR: Android NDK not found. Set ANDROID_NDK_HOME." >&2
  exit 1
fi

CMAKE_BIN="$(command -v cmake || echo /opt/homebrew/bin/cmake)"
STRIP_BIN="$(ls "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-strip | head -n 1)"
READOBJ_BIN="$(ls "$NDK"/toolchains/llvm/prebuilt/*/bin/llvm-readobj | head -n 1)"
JOBS="$(sysctl -n hw.ncpu 2>/dev/null || nproc 2>/dev/null || echo 4)"

if [[ ! -d "$SRC_DIR/.git" ]]; then
  mkdir -p "$BUILD_ROOT"
  git clone --depth 1 "$LLAMA_REPO" "$SRC_DIR"
fi

echo "Using NDK: $NDK"
echo "Using CMake: $CMAKE_BIN"
echo "llama.cpp commit: $(git -C "$SRC_DIR" log -1 --oneline)"
echo "Parallel jobs: $JOBS"

build_abi() {
  local ABI="$1"
  local BUILD_DIR="$BUILD_ROOT/build-$ABI"
  local EXTRA_ARGS=()
  local OPT_FLAGS="-O3 -DNDEBUG"

  if [[ "$ABI" == "armeabi-v7a" ]]; then
    OPT_FLAGS="-march=armv7-a -mfpu=neon-vfpv4 -O3 -DNDEBUG"
    EXTRA_ARGS+=(
      "-DGGML_CPU_ALL_VARIANTS=OFF"
    )
  fi

  echo "=== Configuring $ABI ==="
  "$CMAKE_BIN" -S "$SRC_DIR" -B "$BUILD_DIR" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM=android-26 \
    -DANDROID_STL=c++_static \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_C_FLAGS="$OPT_FLAGS" \
    -DCMAKE_CXX_FLAGS="$OPT_FLAGS" \
    -DBUILD_SHARED_LIBS=OFF \
    -DLLAMA_BUILD_COMMON=ON \
    -DLLAMA_BUILD_TOOLS=ON \
    -DLLAMA_BUILD_SERVER=ON \
    -DLLAMA_BUILD_TESTS=OFF \
    -DLLAMA_BUILD_EXAMPLES=OFF \
    -DLLAMA_BUILD_APP=OFF \
    -DLLAMA_BUILD_UI=OFF \
    -DLLAMA_USE_PREBUILT_UI=OFF \
    -DLLAMA_OPENSSL=OFF \
    -DLLAMA_SUBPROCESS=OFF \
    -DLLAMA_CURL=OFF \
    -DLLAMA_ALL_WARNINGS=OFF \
    -DGGML_OPENMP=OFF \
    -DGGML_NATIVE=OFF \
    -DGGML_LLAMAFILE=OFF \
    -DGGML_BACKEND_DL=OFF \
    ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"}

  echo "=== Building llama-server for $ABI ==="
  "$CMAKE_BIN" --build "$BUILD_DIR" --target llama-server -j "$JOBS"

  local BIN_PATH="$BUILD_DIR/bin/llama-server"
  if [[ ! -f "$BIN_PATH" ]]; then
    echo "ERROR: Expected binary not found at $BIN_PATH" >&2
    exit 1
  fi

  mkdir -p "$OUT_JNI_DIR/$ABI"
  local DEST_SO="$OUT_JNI_DIR/$ABI/libllama_server.so"
  cp "$BIN_PATH" "$DEST_SO"
  "$STRIP_BIN" --strip-unneeded "$DEST_SO"
  chmod 0755 "$DEST_SO"

  echo "=== Output $ABI ==="
  ls -lh "$DEST_SO"
  file "$DEST_SO"
  "$READOBJ_BIN" --needed-libs "$DEST_SO"
}

ABIS=("$@")
if [[ ${#ABIS[@]} -eq 0 ]]; then
  ABIS=("armeabi-v7a" "arm64-v8a")
fi
for abi in "${ABIS[@]}"; do
  build_abi "$abi"
done
echo "Done! Built libllama_server.so for: ${ABIS[*]}"
