#!/bin/bash
set -e
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-$HOME/workspace/tools/android/jdk}
export PATH=$JAVA_HOME/bin:$PATH
SDK=$HOME/workspace/tools/android/sdk
BT=$SDK/build-tools/34.0.0
AJAR=$SDK/platforms/android-34/android.jar
rm -rf build && mkdir -p build/classes build/dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/unsigned.apk -I $AJAR --manifest AndroidManifest.xml build/res.zip --min-sdk-version 29 --target-sdk-version 34 --version-code 33 --version-name 0.33
javac -encoding UTF-8 -source 17 -target 17 -cp $AJAR -d build/classes $(find src -name '*.java')
$BT/d8 --lib $AJAR --output build/dex $(find build/classes -name '*.class')
cd build && cp dex/classes.dex . && zip -q unsigned.apk classes.dex && cd ..
$BT/zipalign -f 4 build/unsigned.apk build/aligned.apk
if [ ! -f dragon.keystore ]; then
  keytool -genkeypair -keystore dragon.keystore -alias dragon -keyalg RSA -keysize 2048 -validity 10000 -storepass "$DRAGON_KS_PASS" -keypass "$DRAGON_KEY_PASS" -dname "CN=Dragon, O=Mido, C=EG"
fi
$BT/apksigner sign --ks dragon.keystore --ks-pass "pass:$DRAGON_KS_PASS" --key-pass "pass:$DRAGON_KEY_PASS" --out dragon.apk build/aligned.apk
$BT/apksigner verify dragon.apk
ls -lh dragon.apk
