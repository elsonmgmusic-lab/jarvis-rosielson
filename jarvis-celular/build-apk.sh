#!/usr/bin/env bash
# Gera o APK release assinado do Jarvis Vídeo com as ferramentas do SDK
# (o daemon do Gradle não funciona nesta VM).
set -e
export JAVA_HOME=$HOME/workspace/jdk17
export ANDROID_HOME=$HOME/workspace/android-sdk
export PATH=$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH
BT=$ANDROID_HOME/build-tools/34.0.0
AJAR=$ANDROID_HOME/platforms/android-34/android.jar
cd "$(dirname "$0")"
LIBS=libs
rm -rf build-manual && mkdir -p build-manual/res-compilado build-manual/gen build-manual/classes

$BT/aapt2 compile --dir app/src/main/res -o build-manual/res-compilado/
$BT/aapt2 link -o build-manual/base.apk -I $AJAR --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --java build-manual/gen --min-sdk-version 29 --target-sdk-version 34 \
  --version-code 20 --version-name 2.2.2 build-manual/res-compilado/*.flat

find app/src/main/java build-manual/gen -name '*.java' > build-manual/fontes.txt
$JAVA_HOME/bin/javac -encoding UTF-8 -source 17 -target 17 \
  -cp $AJAR:$LIBS/ffmpeg-kit/classes.jar:$LIBS/vosk/classes.jar:$LIBS/smart-exception.jar:$LIBS/smart-exception-common.jar:$LIBS/jna/classes.jar \
  -d build-manual/classes @build-manual/fontes.txt

(cd build-manual/classes && zip -qr ../app-classes.jar .)
$BT/d8 --lib $AJAR --min-api 29 --output build-manual/ \
  build-manual/app-classes.jar \
  $LIBS/ffmpeg-kit/classes.jar $LIBS/vosk/classes.jar $LIBS/smart-exception.jar $LIBS/smart-exception-common.jar $LIBS/jna/classes.jar

cp build-manual/base.apk build-manual/sem-assinatura.apk
(cd build-manual && zip -q sem-assinatura.apk classes*.dex)
# bibliotecas nativas (só arm64-v8a: POCO M8 5G)
mkdir -p build-manual/lib/arm64-v8a
cp $LIBS/ffmpeg-kit/jni/arm64-v8a/*.so build-manual/lib/arm64-v8a/
cp $LIBS/vosk/jni/arm64-v8a/*.so build-manual/lib/arm64-v8a/
cp $LIBS/jna/jni/arm64-v8a/*.so build-manual/lib/arm64-v8a/
(cd build-manual && zip -q -r sem-assinatura.apk lib)

$BT/zipalign -f -p 4 build-manual/sem-assinatura.apk build-manual/alinhado.apk
PASS=$(cat ~/workspace/android-keys/teste-muse-senha.txt)
$BT/apksigner sign --ks ~/workspace/android-keys/teste-muse.keystore \
  --ks-pass pass:$PASS --ks-key-alias teste-muse --key-pass pass:$PASS \
  --out build-manual/mix-2.2.2.apk build-manual/alinhado.apk
$BT/apksigner verify --verbose build-manual/mix-2.2.2.apk | head -5
ls -lh build-manual/mix-2.2.2.apk
echo "APK pronto: build-manual/mix-2.2.2.apk"
