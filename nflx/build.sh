#!/bin/zsh
# Builds Netflix.apk (WebView wrapper) without Gradle; signs with the launcher's key (../home.keystore).
set -e -o pipefail
cd "${0:A:h}"

SDK=~/Library/Android/sdk
BT=$SDK/build-tools/35.0.1
JAR=$SDK/platforms/android-34/android.jar
OUT=build

rm -rf $OUT && mkdir -p $OUT/classes $OUT/dex $OUT/gen

$BT/aapt2 compile --dir res -o $OUT/res.zip
$BT/aapt2 link -o $OUT/base.apk -I $JAR --manifest AndroidManifest.xml --java $OUT/gen $OUT/res.zip
javac -nowarn -source 8 -target 8 -bootclasspath $JAR:$BT/core-lambda-stubs.jar -d $OUT/classes $(find src $OUT/gen -name '*.java') 2>&1 | { grep -v -e 'warning: \[options\]' -e '^Note:' -e '^1 warning' || true; }
$BT/d8 --release --min-api 21 --lib $JAR --output $OUT/dex $(find $OUT/classes -name '*.class')
cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f -p 4 $OUT/unsigned.apk $OUT/aligned.apk
$BT/apksigner sign --ks ../home.keystore --ks-pass pass:homehome --out Netflix.apk $OUT/aligned.apk
echo "Built $(pwd)/Netflix.apk"
