#!/usr/bin/env bash
# Run on a disposable GitHub-hosted runner with hardware acceleration.
set -euo pipefail
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
if [[ ! -r /dev/kvm || ! -w /dev/kvm ]]; then
  sudo setfacl -m "u:$(id -un):rw" /dev/kvm
fi
image='system-images;android-34;google_apis;x86_64'
sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "emulator" "$image"
echo no | avdmanager create avd --name SecureCheck --package "$image" --force
adb start-server
emulator -avd SecureCheck -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader_indirect -no-metrics -memory 2048 > "$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true' EXIT
gradle -Pabi=x86_64 :app:assembleDebug
for i in {1..90}; do
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  kill -0 "$pid" || { tail -30 "$RUNNER_TEMP/emulator.log"; exit 1; }
  sleep 2
done
adb shell input keyevent 82
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -a android.intent.action.VIEW -d https://example.org/ -n app.secure.browser.origin/app.secure.browser.MainActivity
for i in {1..40}; do
  if adb logcat -d -s Secure:I | grep -F 'uBlock Origin and media controls ready'; then
    sleep 5
    adb shell pidof app.secure.browser.origin
    adb shell uiautomator dump /sdcard/view.xml >/dev/null
    adb shell cat /sdcard/view.xml | grep -E -o 'Check for downloadable video|Download media, [0-9]+ available|Page unavailable' | head -1
    exit 0
  fi
  sleep 2
done
adb logcat -d -s Secure:V Gecko:V GeckoConsole:V AndroidRuntime:E | tail -90
exit 1
