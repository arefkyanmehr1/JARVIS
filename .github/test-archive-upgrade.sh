#!/usr/bin/env bash
# Installs the published APK, seeds an archive, then tests the exact signed APK to be distributed.
set -euo pipefail
candidate=$(realpath "$1")
test_apk=$(realpath "$2")
work=$(mktemp -d)
export ANDROID_AVD_HOME="$work/avd"
mkdir -p "$ANDROID_AVD_HOME"
emulator_pid=
finish() {
  if [[ -n "$emulator_pid" ]]; then
    adb -s emulator-5554 emu kill >/dev/null 2>&1 || true
    kill "$emulator_pid" 2>/dev/null || true
  fi
  rm -rf "$work"
}
trap finish EXIT
baseline=$(gh release view -R "$GITHUB_REPOSITORY" --json tagName --jq .tagName)
[[ "$baseline" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]
gh release download "$baseline" -R "$GITHUB_REPOSITORY" -p "JARVIS-$baseline.apk" --dir "$work"
image='system-images;android-35;default;x86_64'
sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
"$sdk/sdkmanager" --install 'emulator' "$image" > "$work/sdk.log" || { tail -30 "$work/sdk.log"; exit 1; }
echo no | "$sdk/avdmanager" create avd --name jarvis-upgrade --package "$image"
if [[ -c /dev/kvm && ! -w /dev/kvm ]]; then sudo setfacl -m "u:$(id -un):rw" /dev/kvm; fi
"$ANDROID_HOME/emulator/emulator" -avd jarvis-upgrade -port 5554 -no-window -no-snapshot -no-boot-anim -no-audio -gpu swiftshader_indirect -memory 2048 -cores 2 > "$work/emulator.log" 2>&1 &
emulator_pid=$!
export ANDROID_SERIAL=emulator-5554
booted=false
for attempt in $(seq 1 150); do
  if ! kill -0 "$emulator_pid" 2>/dev/null; then break; fi
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then booted=true; break; fi
  sleep 2
done
if [[ "$booted" != true ]]; then tail -40 "$work/emulator.log"; exit 1; fi
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0
adb install -g "$work/JARVIS-$baseline.apk"
adb install -t "$test_apk"
run_fixture() {
  local method=$1
  adb shell am instrument -w -e archiveUpgradeFixture yes \
    -e class "com.example.ArchiveUpgradeTest#$method" \
    com.aistudio.jarvis.smsai.test/androidx.test.runner.AndroidJUnitRunner | tr -d '\r' | tee "$work/instrument.txt"
  grep -Fq 'OK (1 test)' "$work/instrument.txt"
}
run_fixture seedOldInstall
adb install -r "$candidate"
run_fixture readOldArchiveFromUpdatedChat
echo "Verified an in-place update from $baseline and SMS recall in the updated chat."
