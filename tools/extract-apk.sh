#!/bin/sh
# Extracts what the verification tooling needs from the ORIGINAL LaituShow APK into the git-ignored
# work dir tools/.work/apk (dex files, arm64-v8a libraries, assets/CodeAll.txt).
# Usage: tools/extract-apk.sh /path/to/com.chivotech.laitushow_2.1.4.apk
set -e
APK="$1"
[ -f "$APK" ] || { echo "usage: $0 ORIGINAL.apk" >&2; exit 2; }
HERE=$(cd "$(dirname "$0")" && pwd)
WORK="$HERE/.work/apk"
rm -rf "$WORK" && mkdir -p "$WORK"
unzip -q -o "$APK" 'classes*.dex' 'lib/arm64-v8a/*' 'assets/CodeAll.txt' -d "$WORK"
echo "extracted to $WORK"
