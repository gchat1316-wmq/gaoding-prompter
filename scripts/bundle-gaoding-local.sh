#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/../apps/desktop-gpui"
source scripts/macos-bundle-assets.sh
app=${1:-"$PWD/target/稿定.app"}
test ! -e "$app" || { echo "Choose an unused staging path" >&2; exit 1; }
test -x target/debug/cap-gpui
bin="$app/Contents/MacOS"
res="$app/Contents/Resources"
fw="$app/Contents/Frameworks"
mkdir -p "$bin" "$res/onnxruntime/lib" "$fw"
cp packaging/macos/Info.plist "$app/Contents/Info.plist"
plist="$app/Contents/Info.plist"
plutil -replace CFBundleIdentifier -string studio.koubo.prompt "$plist"
plutil -replace CFBundleName -string 稿定 "$plist"
plutil -replace CFBundleDisplayName -string '稿定' "$plist"
plutil -replace CFBundleExecutable -string 稿定 "$plist"
plutil -replace CFBundleShortVersionString -string 0.4.0 "$plist"
plutil -replace CFBundleVersion -string 4 "$plist"
sed -i '' 's/灵录/稿定/g' "$plist"
plutil -remove CFBundleDocumentTypes "$plist"
plutil -remove CFBundleIconName "$plist"
cp icons/macos/icon.icns "$res/AppIcon.icns"
cp ../../LICENSE "$res/LICENSE"
cp target/debug/cap-gpui "$bin/稿定"
cp ../../target/onnxruntime-osx-*/lib/libonnxruntime.dylib "$res/onnxruntime/lib/"
ditto ../../target/native-deps/Spacedrive.framework "$fw/Spacedrive.framework"
copy_capwise_assets "$PWD/assets" "$res/assets"
while IFS= read -r -d '' lib; do
  codesign -f -s - --timestamp=none "$lib"
done < <(find "$fw" "$res" -type f -name '*.dylib' -print0)
codesign -f -s - --timestamp=none "$fw/Spacedrive.framework"
bash ../gaoding-camera/build.sh "$app/Contents/Helpers/稿定口播相机.app"
codesign -f -s - --timestamp=none "$app"
codesign --verify --strict --deep "$app"
