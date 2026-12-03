#!/usr/bin/env bash
# 构建「短视频闸门」APK
set -euo pipefail
cd "$(dirname "$0")"

BT=/usr/lib/android-sdk/build-tools/29.0.3
SDK=/usr/lib/android-sdk/platforms/android-23/android.jar
ROOT="$PWD"
OUT="$ROOT/build"
KS="$ROOT/../mc2d/tools/dsh-debug.keystore"
R8="$ROOT/../mc2d/tools/r8.jar"
APK_NAME="biliguard-6.2.apk"

echo "==> 1. 清理"
rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex"

echo "==> 2. 编译"
find src -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$SDK" -classpath "$SDK" \
      -d "$OUT/classes" @"$OUT/sources.txt" 2>&1 | grep -v 'bootstrap class path' || true
if [ ! -f "$OUT/classes/com/dsh/biliguard/GuardService.class" ]; then
  echo "编译失败"; exit 1
fi

echo "==> 3. dex"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
java -cp "$R8" com.android.tools.r8.D8 --release --min-api 21 \
     --lib "$SDK" --output "$OUT/dex" @"$OUT/classes.txt"

echo "==> 4. 打包"
"$BT/aapt" package -f -M AndroidManifest.xml -S res -I "$SDK" -F "$OUT/app.unsigned.apk"
(cd "$OUT/dex" && zip -q -X "$OUT/app.unsigned.apk" classes.dex)

echo "==> 5. 对齐签名"
"$BT/zipalign" -f 4 "$OUT/app.unsigned.apk" "$OUT/app.aligned.apk"
java -jar "$BT/apksigner.jar" sign --ks "$KS" \
    --ks-pass pass:android --key-pass pass:android \
    --out "$OUT/$APK_NAME" "$OUT/app.aligned.apk"

echo "==> 6. 校验"
java -jar "$BT/apksigner.jar" verify "$OUT/$APK_NAME" 2>&1 | head -3
"$BT/aapt" dump badging "$OUT/$APK_NAME" | head -4
ls -lh "$OUT/$APK_NAME"
