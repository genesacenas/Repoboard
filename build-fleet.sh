#!/bin/sh
# Fleet build for RepoBoard. Version code and name come from
# AndroidManifest.xml, the single source of truth; this script never
# overrides them. Manual pipeline: aapt2 -> javac -> d8 -> zipalign ->
# apksigner, minSdk 29 / targetSdk 34, signed with the FLEET keystore
# (KEYSTORE_B64). Libraries: the commonmark jars in libs/.
set -e
cd "$(dirname "$0")"
SDK=${ANDROID_HOME:-$HOME/android-sdk}
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
export PATH="$HOME/workspace/tooling/jdk-17.0.20.1+1/bin:$PATH"
export LANG=C.UTF-8
export _JAVA_OPTIONS=-Xmx1400m

if [ -n "$KEYSTORE_B64" ]; then echo "$KEYSTORE_B64" | base64 -d > debug.keystore; fi
if [ ! -f debug.keystore ] && [ -n "$CI" ]; then
  echo "ERROR: no KEYSTORE_B64 secret in CI. A fresh keystore would sign an APK that cannot update the installed app." >&2
  exit 1
fi
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 10000

rm -rf build gen
mkdir -p build/classes build/dex gen

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml \
  --min-sdk-version 29 --target-sdk-version 34 \
  --java gen build/res.zip
echo "Version: $(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml) (code $(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' AndroidManifest.xml))"

LIBS="libs/commonmark.jar:libs/commonmark-ext-gfm-tables.jar:libs/commonmark-ext-gfm-strikethrough.jar"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$JAR:$LIBS" -d build/classes \
  $(find src gen -name '*.java')

"$BT/d8" --min-api 29 --output build/dex --lib "$JAR" \
  $(find build/classes -name '*.class') \
  libs/commonmark.jar libs/commonmark-ext-gfm-tables.jar \
  libs/commonmark-ext-gfm-strikethrough.jar

cp build/base.apk build/app.apk
(cd build/dex && zip -q ../app.apk *.dex)
"$BT/zipalign" -f 4 build/app.apk build/aligned.apk

"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android \
  --ks-key-alias androiddebugkey --key-pass pass:android \
  --out repoboard.apk build/aligned.apk

echo "Built repoboard.apk"
