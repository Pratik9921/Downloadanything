#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
python3 tools/fetch.py
mkdir -p build dist .keys
work=$(mktemp -d "$PWD/build/run.XXXXXX")
root=$PWD
cache="$PWD/.cache"
cd "$work"
mkdir -p classes dex assets mods lib/arm64-v8a
unzip -q "$cache/build-tools_r35_linux.zip"
unzip -q "$cache/platform-35_r02.zip" '*/android.jar'
export PATH="$work/android-15:$PATH"
sdk="$work/android-35/android.jar"
unzip -q "$cache/video.zip" -d mods
unzip -q "$cache/ejs.zip" -d mods
cp "$root/src/resolve.py" mods/
cp "$root/src/resolve.py" assets/lookup.py
PYTHONPATH=mods python3 -B "$root/tests/quality.py"
PYTHONPATH=mods python3 -B "$root/tests/worker.py"
cp "$root"/assets/*.txt assets/
unzip -p "$cache/library.aar" jni/arm64-v8a/libpython.zip.so > assets/py.zip
unzip -p "$cache/ff.aar" jni/arm64-v8a/libffmpeg.zip.so > ff.zip
unzip -jo "$cache/library.aar" jni/arm64-v8a/libpython.so jni/arm64-v8a/libqjs.so -d lib/arm64-v8a
unzip -jo "$cache/ff.aar" jni/arm64-v8a/libffmpeg.so -d lib/arm64-v8a
unzip -jo ff.zip usr/lib/libmp3lame.so -d lib/arm64-v8a
unzip -jo "$cache/jna.aar" jni/arm64-v8a/libjnidispatch.so -d lib/arm64-v8a
unzip -p "$cache/jna.aar" classes.jar > jna.jar
python3 "$root/tools/bundle.py"
python3 "$root/tools/native.py"
java -jar "$cache/ecj.jar" -8 -proc:none -classpath "$sdk:jna.jar" -d classes "$root"/src/*.java
java -jar "$cache/ecj.jar" -8 -proc:none -cp classes:jna.jar -d tests "$root"/tests/*.java
for test in Test Checks FilterTest ResumeTest RetryTest SegmentTest FastYouTubeTest; do
 java -ea -cp tests:classes app.localclip.mp4.$test
done
d8 --min-api 29 --lib "$sdk" --output dex jna.jar classes/app/localclip/mp4/*.class
aapt2 compile --dir "$root/res" -o res.zip
aapt2 link -I "$sdk" --manifest "$root/AndroidManifest.xml" -o unsigned.apk res.zip
zip -jq unsigned.apk dex/classes.dex
zip -q unsigned.apk lib/arm64-v8a/*.so assets/*.txt assets/lookup.py
zip -0q unsigned.apk assets/runtime.zip assets/merge.zip
zipalign -f 4 unsigned.apk aligned.apk
out="$root/dist/LocalClip.apk"
key="$root/.keys/debug.p12"
if [[ ! -f "$key" ]]; then
  keytool -genkeypair -alias debug -keystore "$key" -storepass android -keypass android -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=LocalClip Debug"
fi
apksigner sign --ks "$key" --ks-pass pass:android --v4-signing-enabled false --out "$out" aligned.apk
apksigner verify --verbose "$out"
zipalign -c 4 "$out"
echo "Verified $out"
