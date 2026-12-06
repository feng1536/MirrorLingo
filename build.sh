#!/bin/bash
# 手动构建：aapt2 + javac + d8 + zipalign + apksigner（不依赖 Gradle）
set -e

SRC=${SRC:-/sdcard/Download/screentranslate/str}
BT=${BT:-/root/toolchain/build-tools}
PLATFORM=${PLATFORM:-/root/toolchain/platform}
OUT=${OUT:-/root/build/strout}
AAPT2="${AAPT2:-$(command -v aapt2)}"
JAR="$PLATFORM/android.jar"
KEYSTORE=${KEYSTORE:-/root/build/str.keystore}
KS_PASS=${KS_PASS:-strtranslate}
KS_ALIAS=${KS_ALIAS:-screen}

echo "== 1/6 aapt2 compile =="
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"
"$AAPT2" compile --dir "$SRC/res" -o "$OUT/res.zip"

echo "== 2/6 aapt2 link =="
"$AAPT2" link -o "$OUT/base.apk" -I "$JAR" \
  --manifest "$SRC/AndroidManifest.xml" \
  -R "$OUT/res.zip" \
  -A "$SRC/assets" \
  --java "$OUT/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 5 --version-name 1.3.0 \
  --auto-add-overlay

echo "== 3/6 javac =="
javac -source 8 -target 8 -encoding UTF-8 -nowarn \
  -bootclasspath "$JAR" -classpath "$SRC/libs/tess4a.jar:$SRC/libs/ort.jar" \
  -d "$OUT/classes" \
  $(find "$OUT/gen" "$SRC/src" -name "*.java")

echo "== 4/6 d8 =="
"$BT/d8" --lib "$JAR" --release --min-api 26 --output "$OUT/dex" \
  $(find "$OUT/classes" -name "*.class") "$SRC/libs/tess4a.jar" "$SRC/libs/ort.jar"

echo "== 5/6 package =="
python3 - "$OUT" "$SRC" <<'PY'
import zipfile, shutil, os, sys
out, src = sys.argv[1], sys.argv[2]
base = os.path.join(out, "base.apk")
tmp = os.path.join(out, "app-unsigned.apk")
with zipfile.ZipFile(base) as zi, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zo:
    for it in zi.infolist():
        zo.writestr(it, zi.read(it.filename))
    zo.write(os.path.join(out, "dex", "classes.dex"), "classes.dex")
    so_dirs = [os.environ.get("SO_DIR", "/tmp/dl/tess4a-jni"),
               os.environ.get("ORT_SO_DIR", "/tmp/ppocr/ort-jni")]
    for abi in ("arm64-v8a", "armeabi-v7a"):
        for base in so_dirs:
            d = os.path.join(base, abi)
            if not os.path.isdir(d):
                continue
            for f in sorted(os.listdir(d)):
                zo.write(os.path.join(d, f), "lib/%s/%s" % (abi, f))
print("apk size", os.path.getsize(tmp))
PY

echo "== 6/6 align + sign =="
if command -v zipalign >/dev/null 2>&1; then
  zipalign -f -p 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"
else
  cp "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"
fi
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias "$KS_ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=ScreenTranslate, O=DSH, C=CN" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KS_PASS" --ks-key-alias "$KS_ALIAS" \
  --min-sdk-version 26 --v1-signing-enabled true --v2-signing-enabled true \
  --v3-signing-enabled true --out "$OUT/MirrorLingo.apk" "$OUT/app-aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT/MirrorLingo.apk" | head -4
ls -lh "$OUT/MirrorLingo.apk"
