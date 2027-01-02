#!/usr/bin/env bash
# Run on a disposable GitHub-hosted runner with hardware acceleration.
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
if [[ ! -r /dev/kvm || ! -w /dev/kvm ]]; then
  sudo setfacl -m "u:$(id -un):rw" /dev/kvm
fi
image='system-images;android-34;google_apis;x86_64'
sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "emulator" "$image"
export ANDROID_AVD_HOME="$RUNNER_TEMP/avd"
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --name SecureCheck --package "$image" --path "$ANDROID_AVD_HOME/SecureCheck.avd" --force
# Some command-line tools write the pointer under ~/.config instead of ~/.android.
test -s "$ANDROID_AVD_HOME/SecureCheck.avd/config.ini"
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-34\n' "$ANDROID_AVD_HOME/SecureCheck.avd" > "$ANDROID_AVD_HOME/SecureCheck.ini"
emulator -list-avds | grep -Fx SecureCheck
adb start-server
emulator -avd SecureCheck -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -no-metrics -memory 2048 > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
for i in {1..90}; do
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  kill -0 "$pid" || { tail -30 "$RUNNER_TEMP/emulator.log"; exit 1; }
  sleep 2
done
adb shell settings put system screen_off_timeout 1200000
adb shell svc power stayon true
node scripts/check-media.cjs
if ! command -v ffmpeg >/dev/null; then
  sudo apt-get -o Acquire::Retries=1 -o Acquire::https::Timeout=15 -o Acquire::http::Timeout=15 -o Acquire::Languages=none update -qq
  sudo apt-get install -y -qq --no-install-recommends ffmpeg
fi
bash scripts/test-clips.sh
gradle -PstandalonePreview -Pabi=x86_64 :app:assembleDebug :app:assembleDebugAndroidTest
adb shell input keyevent 82
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
component=app.secure.browser.origin.preview84.test/app.secure.browser.FileCheck
adb shell am instrument -w -e engine gecko "$component" | tee "$RUNNER_TEMP/gecko.txt"
adb shell am instrument -w -e engine webview "$component" | tee "$RUNNER_TEMP/media.txt"
grep -F 'PASS: GeckoView Home' "$RUNNER_TEMP/gecko.txt" || { adb logcat -d -s AndroidRuntime:E Secure:V | tail -35; exit 1; }
grep -F 'PASS: saved and reopened' "$RUNNER_TEMP/media.txt" || { adb logcat -d -s AndroidRuntime:E Secure:V |tail -35; exit 1; }
adb logcat -c
adb shell am start -W -a android.intent.action.VIEW -d https://example.org/ -n app.secure.browser.origin.preview84/app.secure.browser.MainActivity
for i in {1..40}; do
  if adb logcat -d -s Secure:I | grep -F 'uBlock Origin and media controls ready'; then
    sleep 5
    adb shell pidof app.secure.browser.origin.preview84
    adb shell uiautomator dump /sdcard/view.xml >/dev/null
    adb shell cat /sdcard/view.xml > "$RUNNER_TEMP/view.xml"
    grep -o 'text="Download"' "$RUNNER_TEMP/view.xml" || {
      grep -oE '(content-desc|text)="[^"]+"' "$RUNNER_TEMP/view.xml" | cut -c1-96
      break
    }
    ! grep -q 'Check for downloadable video\|Download media,' "$RUNNER_TEMP/view.xml" || exit 1
    read -r x y < <(python3 - "$RUNNER_TEMP/view.xml" <<'PY'
from xml.etree import ElementTree as ET
import re,sys
nodes=ET.parse(sys.argv[1]).findall('.//node[@text="Download"]')
x,y,b,r=map(int,re.findall('[0-9]+',nodes[-1].get("bounds")))
print((x+b)//2,(y+r)//2)
PY
    )
    adb shell input tap "$x" "$y"
    sleep 3
    adb shell uiautomator dump /sdcard/download.xml >/dev/null
    adb shell cat /sdcard/download.xml | grep -o 'text="My downloads"'
    exit 0
  fi
  sleep 2
done
adb logcat -d -s Secure:V Gecko:V GeckoConsole:V AndroidRuntime:E | tail -90
exit 1
