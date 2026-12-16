#!/bin/bash
set -euo pipefail
a=$(cd "$(dirname "$0")/../.." && pwd)
api=${API_JAR:-"$ANDROID_HOME/platforms/android-35/android.jar"}
tools=${TOOLS:-"$ANDROID_HOME/build-tools/35.0.0"}
mkdir -p "$a/build"
job=$(mktemp -d "$a/build/sync.XXXXXX")
cd "$job"
dst=/data/local/tmp/gaoding-${job##*/}
mkdir -p classes
echo 'package studio.koubo.prompt; final class Audio { static final int RATE=Timeline.RATE; }' >Audio.java
javac --release 11 -encoding UTF-8 -classpath "$api" -d classes "$a"/src/{Movie,Timeline}.java Audio.java "$a"/tests/device/SyncProbe.java
jar cf probe.jar -C classes .
"$tools/d8" --min-api 29 --lib "$api" --output probe-dex.jar probe.jar
ffmpeg -loglevel error -y -f lavfi -i "color=black:size=320x180:rate=25:duration=15" -vf "drawbox=x=0:y=0:w=iw:h=ih:color=white:t=fill:enable='eq(n,5)+eq(n,175)+eq(n,373)'" -pix_fmt yuv420p -c:v libx264 -bf 0 flashes.mp4
adb shell mkdir "$dst"
trap 'adb shell rm -r "$dst"' EXIT
adb push flashes.mp4 probe-dex.jar "$dst/"
adb shell "chmod 444 $dst/probe-dex.jar && CLASSPATH=$dst/probe-dex.jar app_process /system/bin studio.koubo.prompt.SyncProbe $dst"
adb pull "$dst/sync.mp4" sync.mp4
python3 "$a/tests/device/verify.py" sync.mp4
echo "$job/sync.mp4"
