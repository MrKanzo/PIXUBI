#!/usr/bin/env bash
set -euo pipefail
mkdir -p validation
candidate=app/build/outputs/apk/release/app-release.apk
testApk=app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
runner=com.pixubi.game.stable.test/androidx.test.runner.AndroidJUnitRunner
for source in 168 169 170; do
  adb uninstall com.pixubi.game.stable.test >/dev/null 2>&1 || true
  adb uninstall com.pixubi.game.stable >/dev/null 2>&1 || true
  adb install "$RUNNER_TEMP/previous-$source.apk"
  adb install "$testApk"
  adb shell am instrument -w -r -e sourceVersion "$source" -e targetVersion 171 \
    -e class 'com.pixubi.game.HangarImportDeviceTest#seedUpgradeFixture' "$runner" | tee "validation/seed-$source.txt"
  grep -F 'OK (1 test)' "validation/seed-$source.txt"
  adb install -r "$candidate"
  adb shell svc wifi disable
  adb shell svc data disable
  adb shell am instrument -w -r -e sourceVersion "$source" -e targetVersion 171 \
    -e class 'com.pixubi.game.HangarImportDeviceTest#verifyUpgradeAndAll48Forms' "$runner" | tee "validation/upgrade-$source.txt"
  grep -F 'OK (1 test)' "validation/upgrade-$source.txt"
done
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r -e class com.pixubi.game.KageAppearanceDeviceTest \
  com.pixubi.game.stable.mystery.test/androidx.test.runner.AndroidJUnitRunner | tee validation/kaptur-render.txt
grep -F 'OK (1 test)' validation/kaptur-render.txt
adb pull /sdcard/Android/data/com.pixubi.game.stable.mystery/files/kage-appearance validation/
