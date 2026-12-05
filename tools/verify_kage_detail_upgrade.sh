#!/usr/bin/env bash
set -euo pipefail

# Two isolated emulator fixtures. Each upgrade preserves its seeded data via install -r.
for source in 168 169; do
  mkdir -p "validation/upgrade-$source"
  adb uninstall com.pixubi.game.stable >/dev/null 2>&1 || true
  adb install "$RUNNER_TEMP/previous-$source.apk"
  adb install -r app/build/outputs/apk/androidTest/release/app-release-androidTest.apk
  adb shell am instrument -w -r -e sourceVersion "$source" -e targetVersion 170 \
    -e class 'com.pixubi.game.HangarImportDeviceTest#seedUpgradeFixture' \
    com.pixubi.game.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "validation/upgrade-$source/seed.txt"
  grep -F 'OK (1 test)' "validation/upgrade-$source/seed.txt"
  adb install -r validation/PIXUBI-KAGE-detail-test.apk
  adb shell svc wifi disable
  adb shell svc data disable
  adb shell am instrument -w -r -e sourceVersion "$source" -e targetVersion 170 \
    -e class 'com.pixubi.game.HangarImportDeviceTest#verifyUpgradeAndAll48Forms' \
    com.pixubi.game.stable.test/androidx.test.runner.AndroidJUnitRunner | tee "validation/upgrade-$source/result.txt"
  adb pull /sdcard/Android/data/com.pixubi.game.stable/files/hangar-verification "validation/upgrade-$source/"
  grep -F 'OK (1 test)' "validation/upgrade-$source/result.txt"
done
