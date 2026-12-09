#!/bin/sh
# Regenerates the driver goldens (app/src/test/resources/golden) by running the ORIGINAL vendor SDK
# in the oracle app on an emulator/device that can execute arm64-v8a code (natively or via the
# emulator's ARM translation). Usage: tools/oracle/regen-goldens.sh /path/to/original.apk [adb-serial]
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
SERIAL=${2:-$(adb get-serialno)}
sh "$REPO/tools/extract-apk.sh" "$1"
"$REPO/gradlew" -p "$HERE" :app:assembleDebug -q
APK_OUT="$HERE/app/build/outputs/apk/debug/app-debug.apk"
adb -s "$SERIAL" install -r -t "$APK_OUT"
adb -s "$SERIAL" shell "rm -rf /sdcard/Android/data/app.inktag.oracle/files"
adb -s "$SERIAL" shell "am instrument -w --no-hidden-api-checks -e mode all app.inktag.oracle/.OracleInstrumentation"
OUT="$REPO/tools/.work/golden_raw"
rm -rf "$OUT"
adb -s "$SERIAL" pull /sdcard/Android/data/app.inktag.oracle/files "$OUT"
G="$REPO/app/src/test/resources/golden"
rm -rf "$G" && mkdir -p "$G"
cp -r "$OUT/image" "$OUT/protocol" "$G/"
echo "goldens written to $G"
