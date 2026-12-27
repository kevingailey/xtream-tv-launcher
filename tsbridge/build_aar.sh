#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
mkdir -p "$REPO_ROOT/app/libs"

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
export PATH="$JAVA_HOME/bin:$(go env GOPATH)/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-/Users/kg/Library/Android/sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/27.3.13750724}"

cd "$SCRIPT_DIR"
gomobile bind -v \
  -target=android/arm,android/arm64 \
  -androidapi=26 \
  -ldflags="-s -w" \
  -o "$REPO_ROOT/app/libs/tsbridge.aar" \
  .
