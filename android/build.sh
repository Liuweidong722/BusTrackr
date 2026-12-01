#!/bin/bash
# BusTrackr Android APK 构建（无需 Gradle：javac + d8 + aapt2 + apksigner）
set -e

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_DIR="$ROOT/android"
TOOLS="/c/bustrackr-tools"
export JAVA_HOME="$TOOLS/jdk/jdk-21.0.13+9"
BT="$TOOLS/sdk/build-tools/34.0.0"
AJ="$TOOLS/sdk/platforms/android-34/android.jar"

JAVA="$JAVA_HOME/bin/java"
JAVAC="$JAVA_HOME/bin/javac"
JAR="$JAVA_HOME/bin/jar"
KEYTOOL="$JAVA_HOME/bin/keytool"

cd "$ANDROID_DIR"
rm -rf build dist
mkdir -p build/classes build/dex build/res-out dist

echo "== 1/6 javac =="
find java -name "*.java" > build/sources.txt
"$JAVAC" -source 8 -target 8 -Xlint:-options -encoding UTF-8 \
  -classpath "$AJ" -d build/classes @build/sources.txt

echo "== 2/6 d8 =="
"$BT/d8.bat" --lib "$AJ" --min-api 26 --output build/dex \
  build/classes/com/bustrackr/app/*.class

echo "== 3/6 aapt2 compile res =="
for f in res/mipmap-mdpi/ic_launcher.png res/mipmap-hdpi/ic_launcher.png \
         res/mipmap-xhdpi/ic_launcher.png res/mipmap-xxhdpi/ic_launcher.png; do
  "$BT/aapt2.exe" compile "$f" -o build/res-out/
done

echo "== 4/6 aapt2 link =="
"$BT/aapt2.exe" link -I "$AJ" \
  --manifest AndroidManifest.xml \
  -R build/res-out/mipmap-mdpi_ic_launcher.flat \
  -R build/res-out/mipmap-hdpi_ic_launcher.flat \
  -R build/res-out/mipmap-xhdpi_ic_launcher.flat \
  -R build/res-out/mipmap-xxhdpi_ic_launcher.flat \
  -A "$ROOT/public" \
  -o build/app-unsigned.apk

echo "== 5/6 dex + align =="
"$JAR" -uf build/app-unsigned.apk -C build/dex classes.dex
"$BT/zipalign.exe" -f 4 build/app-unsigned.apk build/app-aligned.apk

echo "== 6/6 sign =="
if [ ! -f build/keystore.jks ]; then
  "$KEYTOOL" -genkeypair -keystore build/keystore.jks -alias bustrackr \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass bustrackr -keypass bustrackr \
    -dname "CN=BusTrackr, OU=Mobile, O=BusTrackr, C=CN"
fi
"$BT/apksigner.bat" sign --ks build/keystore.jks \
  --ks-pass pass:bustrackr --key-pass pass:bustrackr \
  --out dist/BusTrackr.apk build/app-aligned.apk

"$BT/apksigner.bat" verify --print-certs dist/BusTrackr.apk | head -3
ls -la dist/BusTrackr.apk
echo "BUILD OK → $ANDROID_DIR/dist/BusTrackr.apk"
