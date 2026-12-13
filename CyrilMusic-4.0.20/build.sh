#!/usr/bin/env bash
# CyrilMusic 3.63-ai-4.0 完整重建脚本（含新功能 dex）
# 用法：./build.sh
# 可选环境变量：
#   JAVA_HOME=/path/to/jdk17          编译新功能 Java 与运行 apktool
#   ANDROID_HOME=/path/to/android-sdk 需含 platforms/android-34 与 build-tools/34.0.0
#   BUILD_TOOLS=/path/to/build-tools/34.0.0
#   KEYSTORE=/path/to/your.jks  KS_ALIAS=...  KS_PASS=...  KEY_PASS=...
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
JDK="${JAVA_HOME:-}"
if [ -n "$JDK" ] && [ -x "$JDK/bin/javac" ]; then
  JAVAC="$JDK/bin/javac"; JAVA="$JDK/bin/java"
else
  JAVAC="javac"; JAVA="java"
fi
APKTOOL="$ROOT/tools/apktool.jar"
PROJ="$ROOT/apktool-project"
OUT="$ROOT/dist"
NAME="CyrilMusic-v3.63-ai-4.0.20"
UNSIGNED="$OUT/${NAME}-unsigned.apk"
ALIGNED="$OUT/${NAME}-aligned.apk"
SIGNED="$OUT/${NAME}.apk"
BUILD="$ROOT/build"
FFMPEG_JAR="$ROOT/tools/ffmpeg-kit/classes.jar"

if [ ! -f "$APKTOOL" ]; then echo "缺少 tools/apktool.jar" >&2; exit 1; fi
if [ ! -d "$PROJ" ]; then echo "缺少 apktool-project 目录" >&2; exit 1; fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/android-sdk}}"
BT="${BUILD_TOOLS:-$SDK/build-tools/34.0.0}"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
ZIPALIGN="$BT/zipalign"
APKSIGNER="$BT/apksigner"
D8="$BT/d8"
for f in "$ZIPALIGN" "$APKSIGNER" "$D8"; do
  if [ ! -x "$f" ]; then echo "找不到 $f" >&2; echo "请设置 ANDROID_HOME 或 BUILD_TOOLS" >&2; exit 1; fi
done
if [ ! -f "$ANDROID_JAR" ]; then echo "找不到 $ANDROID_JAR" >&2; exit 1; fi

mkdir -p "$OUT" "$BUILD/classes" "$BUILD/dex"

echo "[1/5] 编译新功能 Java（CyrDisk / CyrPlay / 3D+动态EQ / DSP 面板）..."
rm -rf "$BUILD/classes" "$BUILD/stub-classes"; mkdir -p "$BUILD/classes" "$BUILD/stub-classes"
# 先把 stub 编译成纯 class，作为 classpath；绝不能把 stub 源码编进 classes16.dex，
# 否则会和 APK 原有 dex 里的真实 Codec/CylCodec/AudioSpec 重名，导致解码时加载到空壳类。
find "$ROOT/new-features/stub" -name '*.java' > "$BUILD/stub-sources.txt"
"$JAVAC" -nowarn -encoding UTF-8 -source 8 -target 8 \
  -cp "$ANDROID_JAR" \
  -d "$BUILD/stub-classes" @"$BUILD/stub-sources.txt"
find "$ROOT/new-features/java" -name '*.java' > "$BUILD/sources.txt"
"$JAVAC" -nowarn -encoding UTF-8 -source 8 -target 8 \
  -cp "$ANDROID_JAR:$BUILD/stub-classes:$FFMPEG_JAR" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "[2/5] d8 生成 classes16.dex..."
rm -rf "$BUILD/dex"; mkdir -p "$BUILD/dex"
"$D8" --min-api 24 --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class') "$FFMPEG_JAR"
cp "$BUILD/dex/classes.dex" "$BUILD/classes16.dex"

echo "[3/5] apktool 重建（15 个 dex 的 smali + res + assets + lib）..."
"$JAVA" -Xmx3g -jar "$APKTOOL" b "$PROJ" -o "$UNSIGNED"

echo "[4/5] 把 classes16.dex 注入 APK..."
python3 - "$UNSIGNED" "$BUILD/classes16.dex" <<'PY'
import sys, zipfile, shutil
apk, dex = sys.argv[1], sys.argv[2]
tmp = apk + ".tmp"
with zipfile.ZipFile(apk) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        if item.filename == "classes16.dex":
            continue
        zout.writestr(item, zin.read(item.filename))
    zout.write(dex, "classes16.dex")
shutil.move(tmp, apk)
print("classes16.dex injected")
PY

echo "[5/5] zipalign + 签名 + 校验..."
"$ZIPALIGN" -p -f 4 "$UNSIGNED" "$ALIGNED"

KEYSTORE="${KEYSTORE:-$ROOT/keystore/cyrilmusic-release.jks}"
KS_ALIAS="${KS_ALIAS:-cyrilmusic}"
: "${KS_PASS:?请设置 KS_PASS 环境变量}"
KEY_PASS="${KEY_PASS:-$KS_PASS}"

"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-key-alias "$KS_ALIAS" \
  --ks-pass "pass:$KS_PASS" \
  --key-pass "pass:$KEY_PASS" \
  --out "$SIGNED" "$ALIGNED"

"$APKSIGNER" verify --print-certs "$SIGNED" | grep -E "Signer #1 certificate (DN|SHA-256)" || true
"$ZIPALIGN" -c -p 4 "$SIGNED"
"$BT/aapt" dump badging "$SIGNED" | head -1 || true
ls -lh "$SIGNED"
echo "完成：$SIGNED"
