#!/bin/bash
# Runs the on-device test and always collects its screenshots.
./gradlew --no-daemon connectedDebugAndroidTest
result=$?
adb pull /sdcard/Download/shots shots || mkdir -p shots
adb logcat -d -t 3000 > shots/logcat.txt
exit $result
