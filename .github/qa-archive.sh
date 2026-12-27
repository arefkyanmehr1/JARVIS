set -euo pipefail
adb install -g JARVIS-v3.0.0.apk
adb install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
fixture() {
  adb shell am instrument -w -e archiveUpgradeFixture yes -e class "com.example.ArchiveUpgradeTest#$1" com.aistudio.jarvis.smsai.test/androidx.test.runner.AndroidJUnitRunner | tee /tmp/jarvis-test.txt
  grep -F 'OK (1 test)' /tmp/jarvis-test.txt
}
fixture seedOldInstall
adb install -r JARVIS-v3.0.1.apk
fixture readOldArchiveFromUpdatedChat
