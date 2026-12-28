#!/usr/bin/env bash
set -u
NDK="${ANDROID_NDK_ROOT:-$ANDROID_HOME/ndk/27.2.12479018}"
export PATH="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin:$PATH"
mkdir -p /tmp/out
build_stockfish() {
  git clone --depth 1 https://github.com/official-stockfish/Stockfish.git /tmp/sf 2>/dev/null || true
  cd /tmp/sf/src
  make clean >/dev/null 2>&1 || true
  make -j"$(nproc)" build ARCH=armv8 COMP=ndk E=no
  "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" stockfish
  cp stockfish /tmp/out/stockfish
}
build_stockfish
