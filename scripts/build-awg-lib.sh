#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
AWG_DIR="$ROOT_DIR/awg_client"
ABI="${1:-arm64-v8a}"
API_LEVEL="${ANDROID_NATIVE_API_LEVEL:-21}"
NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"

case "$(uname -s)" in
  MINGW*|MSYS*|CYGWIN*) HOST_TAG=windows-x86_64 ;;
  Linux) HOST_TAG=linux-x86_64 ;;
  Darwin) HOST_TAG=darwin-x86_64 ;;
  *) echo "Unsupported Android build host" >&2; exit 1 ;;
esac

case "$ABI" in
  arm64-v8a)
    GOARCH="arm64"
    CLANG_PREFIX="aarch64-linux-android"
    ;;
  armeabi-v7a)
    GOARCH="arm"
    CLANG_PREFIX="armv7a-linux-androideabi"
    ;;
  x86_64)
    GOARCH="amd64"
    CLANG_PREFIX="x86_64-linux-android"
    ;;
  *)
    echo "Unsupported ABI: $ABI" >&2
    exit 1
    ;;
esac

if [[ -z "$NDK_DIR" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  NDK_DIR="$(find "$ANDROID_SDK_ROOT/ndk" -maxdepth 1 -mindepth 1 -type d 2>/dev/null | sort -V | tail -n1 || true)"
fi

if [[ -z "$NDK_DIR" ]]; then
  echo "NDK not found." >&2
  exit 1
fi

TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/$HOST_TAG/bin"
CLANG="$TOOLCHAIN/clang"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs/$ABI"
mkdir -p "$OUT_DIR"

echo "Building CRIMSON AmneziaWG $ABI -> $OUT_DIR/libcrimson_awg.so"
(
  cd "$AWG_DIR"
  go mod tidy
  GOOS=android GOARCH="$GOARCH" GOARM=7 CGO_ENABLED=1 \
    CC="$CLANG --target=${CLANG_PREFIX}${API_LEVEL}" \
    go build -trimpath -ldflags='-s -w -extldflags=-Wl,-z,max-page-size=16384' -o "$OUT_DIR/libcrimson_awg.so" .
)
echo "Done: $OUT_DIR/libcrimson_awg.so"
