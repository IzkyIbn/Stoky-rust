#!/usr/bin/env bash
# Dijalankan di emulator: APK rilis (R8) harus terpasang, terbuka, dan tidak crash.
set -u
apk=app/build/outputs/apk/release/app-release.apk
adb install "$apk" || exit 1
adb logcat -c
adb shell am start -W -n com.stoky.r/com.stoky.kyy.MainActivity || exit 1
sleep 20
if adb logcat -d | grep -E "FATAL EXCEPTION|UnsatisfiedLinkError|ClassNotFoundException: com\.stoky"; then
  echo "::error::APK rilis crash atau kelas hilang"; exit 1
fi
adb shell pidof com.stoky.r || { echo "::error::Aplikasi rilis tidak berjalan"; exit 1; }
