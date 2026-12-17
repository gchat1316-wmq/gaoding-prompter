#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
root=$PWD
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
bt=${TOOLS:-"$sdk/build-tools/35.0.0"}
api=${API_JAR:-"$sdk/platforms/android-35/android.jar"}
cache=${CACHE:-"$HOME/.cache/koubo"}
mkdir -p "$cache" "$root/build"
temp=$(mktemp -d "$root/build/job.XXXXXX")
cleanup() {
  if [[ "$temp" == "$root/build/job."* ]]; then
    rm -r "$temp"
  fi
}
trap cleanup EXIT
cd "$temp"
mkdir -p classes assets lib dex tests
fetch() {
  f="$cache/${1##*/}"
  if [ ! -s "$f" ]; then
    curl -fsSL --retry 3 "$1" -o "$f.part"
    mv "$f.part" "$f"
  fi
  printf '%s  %s\n' "$2" "$f" | shasum -a 256 -c -
}
fetch https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/0.3.75/vosk-android-0.3.75.aar ab2f8b91ac8051561aa325546b35fed9a68b36b8121bac5c6fb927525c4adfad
unzip -q "$f" -d vosk
fetch https://repo.maven.apache.org/maven2/net/java/dev/jna/jna/5.18.1/jna-5.18.1.aar 7f053e3ec99e14dd71259c82c1c8a02738d64a13c31226b2acc170f3060951e0
unzip -q "$f" -d jna
fetch https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip 3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba
cp "$f" assets/mandarin.zip
fetch https://repo.maven.apache.org/maven2/com/microsoft/onnxruntime/onnxruntime-android/1.22.0/onnxruntime-android-1.22.0.aar 04a4617a9c797cf49225595e45b5546081cb34c86ac817581141577d3b7dbfe2
unzip -q "$f" -d ort
cp "$root"/assets/* assets/
for abi in arm64-v8a armeabi-v7a x86_64; do
   mkdir "lib/$abi"
   cp vosk/jni/"$abi"/*.so jna/jni/"$abi"/*.so ort/jni/"$abi"/*.so "lib/$abi/"
done
javac --release 11 -encoding UTF-8 -d tests "$root/src/Captions.java" "$root/src/Tracker.java" "$root/src/Framing.java" "$root/src/Limits.java" "$root/src/Timeline.java" "$root/src/JpegFrames.java" "$root"/tests/*.java
java -cp tests studio.koubo.prompt.FramingTest
java -cp tests studio.koubo.prompt.LimitsTest
java -cp tests studio.koubo.prompt.CaptionsTest
java -cp tests studio.koubo.prompt.TrackerTest
java -cp tests studio.koubo.prompt.TimelineTest
java -cp tests studio.koubo.prompt.JpegFramesTest
manifest="$root/AndroidManifest.xml"
suffix=""
if [ "${LAN_SOURCE:-0}" = 1 ]; then
  suffix="-联网"
  sed -e 's|<application |<uses-permission android:name="android.permission.INTERNET"/>\
    <application android:usesCleartextTraffic="true" |' "$manifest" > AndroidManifest.xml
  manifest="$temp/AndroidManifest.xml"
fi
"$bt/aapt2" compile --dir "$root/res" -o res.zip
"$bt/aapt2" link -o main.apk -I "$api" --manifest "$manifest" -A assets -0 zip -0 mp4 res.zip
javac --release 11 -encoding UTF-8 -classpath "$api:vosk/classes.jar:jna/classes.jar:ort/classes.jar" -d classes "$root"/src/*.java
jar cf app.jar -C classes .
"$bt/d8" --min-api 29 --lib "$api" --output dex app.jar vosk/classes.jar jna/classes.jar ort/classes.jar
zip -q -j main.apk dex/*.dex
zip -qr main.apk lib
"$bt/zipalign" -f 4 main.apk aligned.apk
key="$cache/koubo-debug.jks"
if [ ! -f "$key" ]; then
   keytool -genkeypair -keystore "$key" -alias koubo -keyalg RSA -keysize 3072 -validity 3650 -dname "CN=Koubo Local Debug" -storepass android -keypass android
   chmod 600 "$key"
fi
apk="$root/build/稿定-Android${suffix}.apk"
"$bt/apksigner" sign --ks "$key" --ks-pass pass:android --out "$apk" aligned.apk
"$bt/apksigner" verify --verbose "$apk"
"$bt/zipalign" -c 4 "$apk"
shasum -a 256 "$apk"
