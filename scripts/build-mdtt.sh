#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$ROOT_DIR/mdtt"

read -r -a target_abis <<< "${TARGET_ABIS:-arm64-v8a armeabi-v7a x86_64}"
for abi in "${target_abis[@]}"; do
  ldflags="-s -w"
  case "$abi" in
    arm64-v8a) arch=arm64 ;;
    armeabi-v7a) arch=arm ;;
    x86_64) arch=amd64; ldflags+=" -R 16384" ;;
    *) echo "Unsupported ABI: $abi" >&2; exit 1 ;;
  esac
  out="$ROOT_DIR/app/src/main/jniLibs/$abi"
  mkdir -p "$out"
  (cd "$SRC" && GOOS=linux GOARCH=$arch GOARM=7 CGO_ENABLED=0 \
    go build -mod=readonly -trimpath -ldflags="$ldflags" -o "$out/libmdtt.so" ./cmd/client)
done
echo "MDTT client built"
