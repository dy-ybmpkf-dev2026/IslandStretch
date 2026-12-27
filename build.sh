#!/system/bin/sh
# Builds the IslandStretch LSPosed module APK on-device with the Termux
# toolchain that lives in /data/local/tmp/termuxdl.
set -e

PROJ="$(cd "$(dirname "$0")" && pwd)"
P=/data/local/tmp/termuxdl/extract/data/data/com.termux/files/usr
SDK=/data/local/tmp/termuxdl/android-37.0/android.jar
BUILD="$PROJ/build"

export PREFIX="$P"
export JAVA_HOME="$P/lib/jvm/java-17-openjdk"
export PATH="$JAVA_HOME/bin:$P/bin:$PATH"
export LD_LIBRARY_PATH="$JAVA_HOME/lib:$P/lib"

rm -rf "$BUILD"
mkdir -p "$BUILD/res" "$BUILD/stubs" "$BUILD/classes" "$BUILD/dex"

echo "[1/6] aapt2 compile"
aapt2 compile --dir "$PROJ/res" -o "$BUILD/res.zip"

echo "[2/6] aapt2 link"
aapt2 link -o "$BUILD/base.apk" -I "$SDK" \
    --manifest "$PROJ/AndroidManifest.xml" \
    -A "$PROJ/assets" \
    --java "$BUILD/gen" \
    "$BUILD/res.zip"

echo "[3/6] javac stubs"
javac -source 8 -target 8 -encoding UTF-8 -classpath "$SDK" \
    -d "$BUILD/stubs" $(find "$PROJ/stubs" -name '*.java')

echo "[4/6] javac module"
javac -source 8 -target 8 -encoding UTF-8 -classpath "$SDK:$BUILD/stubs" \
    -d "$BUILD/classes" $(find "$PROJ/src" -name '*.java')

echo "[5/6] d8"
java -cp "$P/share/java/d8.jar" com.android.tools.r8.D8 \
    --lib "$SDK" --min-api 33 --output "$BUILD/dex" \
    $(find "$BUILD/classes" -name '*.class')

echo "[6/6] package + sign"
cd "$BUILD"
jar --update --file base.apk -C dex classes.dex
if [ ! -f "$PROJ/debug.jks" ]; then
    keytool -genkeypair -keystore "$PROJ/debug.jks" -storepass android -keypass android \
        -alias islandstretch -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=IslandStretch, O=IslandStretch, C=CN"
fi
java -jar "$P/share/java/apksigner.jar" sign \
    --ks "$PROJ/debug.jks" --ks-pass pass:android --key-pass pass:android \
    --v1-signing-enabled true --v2-signing-enabled true \
    --out "$PROJ/islandstretch.apk" "$BUILD/base.apk"
ls -la "$PROJ/islandstretch.apk"
echo "BUILD OK"
