#!/bin/zsh
# Builds Home.apk without Gradle: aapt2 -> javac -> d8 -> zipalign -> apksigner.
set -e -o pipefail
cd "${0:A:h}"

SDK=~/Library/Android/sdk
BT=$SDK/build-tools/35.0.1
JAR=$SDK/platforms/android-34/android.jar
OUT=build

rm -rf $OUT && mkdir -p $OUT/classes $OUT/dex $OUT/gen

# The place the weather and clock are for is yours: Place.java is not tracked, it starts as a copy of the example.
[[ -f src/com/kb/home/Place.java ]] || cp Place.java.example src/com/kb/home/Place.java

$BT/aapt2 compile --dir res -o $OUT/res.zip
$BT/aapt2 link -o $OUT/base.apk -I $JAR --manifest AndroidManifest.xml -A assets --java $OUT/gen $OUT/res.zip
javac -nowarn -source 8 -target 8 -bootclasspath $JAR:$BT/core-lambda-stubs.jar -d $OUT/classes $(find src $OUT/gen -name '*.java') 2>&1 | { grep -v -e 'warning: \[options\]' -e '^Note:' -e '^1 warning' || true; }
$BT/d8 --release --min-api 21 --lib $JAR --output $OUT/dex $(find $OUT/classes -name '*.class')
cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -f -p 4 $OUT/unsigned.apk $OUT/aligned.apk

# Local signing key, created once; the projector only needs the same key for updates.
[[ -f home.keystore ]] || keytool -genkeypair -keystore home.keystore -storepass homehome -keypass homehome \
  -alias home -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Home" >/dev/null 2>&1
$BT/apksigner sign --ks home.keystore --ks-pass pass:homehome --out Home.apk $OUT/aligned.apk
echo "Built $(pwd)/Home.apk"
