#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")"

SDK="$HOME/Android/Sdk"
BT="$SDK/build-tools/36.1.0"
AJ="$SDK/platforms/android-34/android.jar"
JAVA_HOME="${JAVA_HOME:-/opt/android-studio/jbr}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

OUT="build"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/gen" "$OUT/dex"

"$BT/aapt2" compile --dir res -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" --manifest AndroidManifest.xml -I "$AJ" --java "$OUT/gen" \
  --min-sdk-version 30 --target-sdk-version 34 --auto-add-overlay "$OUT/res.zip"

find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac --release 17 -nowarn -encoding UTF-8 -cp "$AJ" -d "$OUT/classes" @"$OUT/sources.txt"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --min-api 30 --lib "$AJ" --output "$OUT/dex" @"$OUT/classes.txt"

cp "$OUT/base.apk" "$OUT/unsigned.apk"
python3 - "$OUT/unsigned.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(sys.argv[2], 'classes.dex')
PY

"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
if [ ! -f keystore.jks ]; then
  keytool -genkeypair -keystore keystore.jks -alias stub \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass altdbstub -keypass altdbstub -dname "CN=KsuWebUIPin,O=Pu94X" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks keystore.jks --ks-pass pass:altdbstub --key-pass pass:altdbstub \
  --out ksuwebuipin.apk "$OUT/aligned.apk"
sha256sum ksuwebuipin.apk
echo "BUILD OK: $(pwd)/ksuwebuipin.apk"
