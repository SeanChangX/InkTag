#!/bin/sh
# Regenerates app/src/main/assets/driver/{epd_catalog.tsv,power_profiles.bin} from the ORIGINAL APK.
#   1. extract the dex files (tools/extract-apk.sh)
#   2. decompile the vendor tables with jadx, keeping literal constants
#   3. run the decompiled tables on a plain JVM (harness/DumpData.java) -> dump.json
#   4. gen_driver_assets.py: independent re-parse of the Java literals, bit-exact checks, write assets
# Needs: JDK 17+, python3, and a jadx jar exposing jadx.api (JADX_JAR=/path/to/jadx-*-all.jar).
# Usage: JADX_JAR=... tools/driver-assets/regen.sh /path/to/original.apk
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
REPO=$(cd "$HERE/../.." && pwd)
WORK="$REPO/tools/.work"
[ -n "$JADX_JAR" ] || { echo "set JADX_JAR to a jadx jar with the jadx.api classes" >&2; exit 2; }
sh "$REPO/tools/extract-apk.sh" "$1"
SRC="$WORK/decompiled"
rm -rf "$SRC" && mkdir -p "$SRC"
for dex in "$WORK"/apk/classes*.dex; do
  java -cp "$JADX_JAR" "$HERE/DecompileTables.java" "$dex" "$SRC" com.tnepd.entities. com.tnepd.ImageProcess.DitherPalette \
    com.tnepd.driver.bean.EPDInfo com.tnepd.driver.bean.PowerProfileData com.tnepd.driver.screen.ScreenType c.c c.b com.tnepd.utils.h >/dev/null
done
H="$WORK/harness"
rm -rf "$H" && mkdir -p "$H/src" "$H/out"
(cd "$SRC" && find com/tnepd/entities com/tnepd/ImageProcess/DitherPalette.java com/tnepd/driver/bean com/tnepd/driver/screen c/c.java c/b.java com/tnepd/utils/h.java -name '*.java' | while read f; do mkdir -p "$H/src/$(dirname "$f")"; cp "$f" "$H/src/$f"; done)
cp -r "$HERE/harness/stub/." "$H/src/"
cp "$HERE/harness/DumpData.java" "$H/src/com/tnepd/entities/"
# the harness keeps the raw JSON of each power profile next to the parsed values
sed -i 's/public String name;/public String name;\n    public String raw;/' "$H/src/com/tnepd/driver/bean/PowerProfileData.java"
javac -nowarn -d "$H/out" $(find "$H/src" -name '*.java')
java -cp "$H/out" com.tnepd.entities.DumpData > "$WORK/dump.json"
python3 -I "$HERE/gen_driver_assets.py" --dump "$WORK/dump.json" --src "$SRC" --out "$REPO/app/src/main/assets/driver"
