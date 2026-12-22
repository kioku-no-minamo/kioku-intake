#!/data/data/com.termux/files/usr/bin/bash
# Kioku Intake — 手动构建链（无需 Gradle/网络）
set -euo pipefail

PROJ="$(cd "$(dirname "$0")" && pwd)"
SDK="$HOME/android-sdk"
PLATFORM="$SDK/platforms/android-35/android.jar"
BT="$SDK/build-tools/35.0.0"
STDLIB="/data/data/com.termux/files/usr/opt/kotlin/lib/kotlin-stdlib.jar"
KEYSTORE="$HOME/.android/debug.keystore"
OUT="$PROJ/build"
OCR_AAR="$PROJ/third_party/ocr/rapidocr-android-onnx-1.3.0.aar"
OCR_DIR="$OUT/ocr-aar"
OCR_JAR="$OCR_DIR/classes.jar"
BARCODE_JAR="$PROJ/third_party/barcode/zxing-core-3.5.3.jar"
MIN_SDK=26
TARGET_SDK=36
VERSION_NAME="$(grep -oP '(?<=android:versionName=")[^"]+' "$PROJ/app/src/main/AndroidManifest.xml" | head -1 || true)"
VERSION_NAME="${VERSION_NAME:-1.0}"
FILTER='jansi|Failed to load native library|WARNING:'

echo "==> clean"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "==> extract OCR AAR"
if [ ! -f "$OCR_AAR" ]; then echo "!! missing $OCR_AAR"; exit 1; fi
mkdir -p "$OCR_DIR"
unzip -q -o "$OCR_AAR" classes.jar 'jni/*' 'assets/*' -d "$OCR_DIR"
if [ ! -f "$OCR_JAR" ]; then echo "!! RapidOCR classes.jar missing"; exit 1; fi
if [ ! -f "$BARCODE_JAR" ]; then echo "!! missing $BARCODE_JAR"; exit 1; fi

echo "==> aapt2 compile"
# --dir 会把**所有**资源都编进去（包括 res/font/*.ttf）。
# 早先这里只挑 *.xml 逐个 compile，字体因此从来没进资源表，
# 生成的 R.java 里没有 R.font，kotlinc 直接报 unresolved reference 'font'。
rm -f "$OUT/res.zip"
aapt2 compile --dir "$PROJ/app/src/main/res" -o "$OUT/res.zip"

echo "==> aapt2 link"
aapt2 link -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest "$PROJ/app/src/main/AndroidManifest.xml" \
  --java "$OUT/gen" \
  --min-sdk-version $MIN_SDK \
  --target-sdk-version $TARGET_SDK \
  --auto-add-overlay \
  "$OUT/res.zip"

echo "==> javac (R.java)"
javac -source 17 -target 17 -nowarn -encoding UTF-8 \
  -classpath "$PLATFORM" -d "$OUT/classes" \
  $(find "$OUT/gen" -name '*.java') 2>&1 | grep -Ev 'bootstrap class path|source value 17|target value 17|suppress this warning' || true

echo "==> kotlinc"
if [ ! -d "$PROJ/shared/src" ]; then
  echo "!! shared submodule missing: run git submodule update --init --recursive"
  exit 1
fi
if kotlinc -jvm-target 17 -nowarn \
    -classpath "$PLATFORM:$OUT/classes:$OCR_JAR:$BARCODE_JAR" \
    -d "$OUT/classes" \
    $(find "$PROJ/app/src/main/java" "$PROJ/shared/src" -name '*.kt') > "$OUT/kotlinc.log" 2>&1; then
  grep -Ev "$FILTER" "$OUT/kotlinc.log" || true
else
  echo "---- kotlinc 错误 ----"
  grep -Ev "$FILTER" "$OUT/kotlinc.log" || true
  echo "!! Kotlin 编译失败"
  exit 1
fi
grep -Ev "$FILTER" "$OUT/kotlinc.log" || true

if [ ! -f "$OUT/classes/com/kiokunominamo/intake/MainActivity.class" ]; then
  echo "!! 缺少 MainActivity.class，编译未完成"
  exit 1
fi

echo "==> d8"
# 与 build.ps1 保持一致：先把 class 打成 jar 再喂给 d8。
# 直接列 class 文件会在参数上堆几千个路径，Windows 侧已经因为这个撞过
# 「The command line is too long」；两边统一用 jar，d8 也更快。
CLASS_COUNT=$(find "$OUT/classes" -name '*.class' | wc -l)
echo "classes: $CLASS_COUNT"
rm -f "$OUT/classes.jar"
( cd "$OUT/classes" && zip -q -r "$OUT/classes.jar" . )
d8 --release --min-api $MIN_SDK --lib "$PLATFORM" \
   --output "$OUT/dex" "$OUT/classes.jar" "$STDLIB" "$OCR_JAR" "$BARCODE_JAR"

echo "==> package"
cp "$OUT/base.apk" "$OUT/app-unsigned.apk"
( cd "$OUT/dex" && zip -q -u "$OUT/app-unsigned.apk" classes.dex )
# Package native OCR libraries under lib/<abi>/ (manifest extractNativeLibs=true).
mkdir -p "$OUT/lib"
cp -R "$OUT/ocr-aar/jni/." "$OUT/lib/"
( cd "$OUT" && zip -q -r "$OUT/app-unsigned.apk" lib )
# Add assets from a staged copy so archive paths are assets/<...> with forward slashes.
mkdir -p "$OUT/assets"
cp -R "$PROJ/app/src/main/assets/." "$OUT/assets/"
cp -R "$OCR_DIR/assets/." "$OUT/assets/"
rm -f "$OUT/assets/.gitkeep"
( cd "$OUT" && zip -q -r "$OUT/app-unsigned.apk" assets )
zipalign -f -p 4 "$OUT/app-unsigned.apk" "$OUT/app-aligned.apk"

echo "==> sign"
APK="$PROJ/KiokuIntake-$VERSION_NAME.apk"
rm -f "$APK"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --ks-key-alias androiddebugkey \
  --min-sdk-version $MIN_SDK \
  --out "$APK" "$OUT/app-aligned.apk"
"$BT/apksigner" verify --min-sdk-version $MIN_SDK "$APK"

echo "==> done: $APK ($(du -h "$APK" | cut -f1))"
