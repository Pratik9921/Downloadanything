#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../shields"
bin="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to NDK r27d}/toolchains/llvm/prebuilt/linux-x86_64/bin"
cargo run --locked --release --bin compile
for pair in arm64-v8a:aarch64-linux-android armeabi-v7a:armv7-linux-androideabi ${EXTRA_TARGET:-}; do
  abi=${pair%:*}
  target=${pair#*:}
  clangTarget=${target/armv7-/armv7a-}
  linker="$bin/${clangTarget}29-clang"
  export "CC_${target//-/_}=$linker" "AR_${target//-/_}=$bin/llvm-ar"
  RUSTFLAGS="-C linker=$linker -C link-arg=-Wl,-z,max-page-size=16384" cargo build --locked --release --target "$target" --lib
  mkdir -p "../app/build/shields/$abi"
  cp "target/$target/release/libsecure_shields.so" "../app/build/shields/$abi/"
done
