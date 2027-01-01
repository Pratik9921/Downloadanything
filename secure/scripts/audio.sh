#!/usr/bin/env bash
# Extract only the two dynamically linked LAME encoders used by the on-device converter.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .cache app/build/audio
aar=${FF_AAR:-.cache/ff.aar}
if [[ ! -f $aar ]]; then
  curl -fsSL --retry 3 https://repo.maven.apache.org/maven2/io/github/junkfood02/youtubedl-android/ffmpeg/0.18.1/ffmpeg-0.18.1.aar -o "$aar"
fi
echo "0a87ffa6cf912b0fe76c1a99b9107f543ee2f247935fae2c71f0822eb7bc5f49  $aar" | sha256sum -c
for abi in arm64-v8a armeabi-v7a ${EXTRA_ABI:-}; do
  mkdir -p "app/build/audio/$abi"
  unzip -p "$aar" "jni/$abi/libffmpeg.zip.so" >.cache/ff.zip
  unzip -p .cache/ff.zip usr/lib/libmp3lame.so >"app/build/audio/$abi/libmp3lame.so"
done
rm .cache/ff.zip
