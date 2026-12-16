#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
app=${1:?specify app bundle path}
contents="$app/Contents"
res="$contents/Resources"
fw="$contents/Frameworks"
cache=${CACHE:-"$HOME/.cache/koubo"}
mkdir -p "$contents/MacOS" "$res" "$fw" "$cache"
fetch(){
  f="$cache/$1"
  if [ ! -s "$f" ]; then
    curl -fsSL --retry 3 "$2" -o "$f.part"
    mv "$f.part" "$f"
  fi
  printf '%s  %s\n' "$3" "$f" | shasum -a 256 -c -
}
fetch vosk-mac.whl https://files.pythonhosted.org/packages/44/19/5e8299237bc2005c3d155d3b48adba6fd6484465ad5c970302fc1d37947d/vosk-0.3.44-py3-none-macosx_10_6_universal2.whl 029d0b3d6a5cff874c575b8a5814a4cccfb37608cff52e846c02a8c67a882801
lib="$fw/libvosk.dylib"
unzip -p "$f" vosk/libvosk.dyld > "$lib"
lipo "$lib" -thin arm64 -output "$lib.arm64"
mv "$lib.arm64" "$lib"
install_name_tool -id @executable_path/../Frameworks/libvosk.dylib "$lib"
codesign -f -s - --timestamp=none "$lib"
fetch vosk-model-small-cn-0.22.zip https://alphacephei.com/vosk/models/vosk-model-small-cn-0.22.zip 3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba
unzip -qo "$f" -d "$res"
cp Info.plist "$contents/"
cp ../desktop-gpui/icons/macos/icon.icns "$res/AppIcon.icns"
cp ../koubo-android/assets/{demo.mp4,demo-notice.txt,Apache-2.0.txt} "$res/"
printf '%s\n' 'Vosk 0.3.44 and vosk-model-small-cn-0.22 — Alpha Cephei Inc., Apache License 2.0' 'https://github.com/alphacep/vosk-api' 'https://alphacephei.com/vosk/models' > "$res/Vosk.txt"
writer="$res/Writer"
mkdir -p "$writer"
fetch llama.zip https://github.com/ggml-org/llama.cpp/releases/download/b6301/llama-b6301-bin-macos-arm64.zip 23bf566a239f97b80457c38dbed5172eeebc941e7825151d44b6cc0be35373ee
unzip -qjo "$f" 'build/bin/llama-cli' 'build/bin/libggml*.dylib' 'build/bin/libllama.dylib' 'build/bin/LICENSE*' 'build/bin/*.metal' 'build/bin/*.h' -d "$writer"
for exe in "$writer"/*.dylib "$writer/llama-cli"; do
  codesign -f -s - --timestamp=none "$exe"
done
fetch qwen-license.txt https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/raw/9217f5db79a29953eb74d5343926648285ec7e67/LICENSE 832dd9e00a68dd83b3c3fb9f5588dad7dcf337a0db50f7d9483f310cd292e92e
cp "$f" "$writer/"
fetch qwen.gguf https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/9217f5db79a29953eb74d5343926648285ec7e67/qwen2.5-0.5b-instruct-q5_k_m.gguf 041474553fcabfc2a2d67903f9d2c2e50bd92528e670da4f33b5d0ce6e59fd55
cp -c "$f" "$writer/" || cp "$f" "$writer/"
swiftc -parse-as-library -swift-version 5 -O -target arm64-apple-macos13.3 -import-objc-header Vosk.h *.swift "$lib" -o "$contents/MacOS/PortraitStudio"
codesign -f -s - --timestamp=none "$app"
codesign --verify --strict --deep "$app"
