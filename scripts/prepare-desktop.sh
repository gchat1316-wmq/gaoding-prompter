#!/bin/bash
set -euo pipefail
root=$(cd "$(dirname "$0")/.." && pwd)
dst=${1:-"$root/build/capwise"}
rev=7bece0e47171ab65cfdd64f63562cc651c9b5e1c
if [ -e "$dst" ]; then
  echo "请选择一个尚不存在的目录，已有文件会保留。" >&2
  exit 1
fi
mkdir -p "$(dirname "$dst")"
git clone --depth 1 --branch v0.3.27 --single-branch https://github.com/joeseesun/capwise.git "$dst"
cd "$dst"
test "$(git rev-parse HEAD)" = "$rev" || { echo "上游版本与预期不符" >&2; exit 1; }
git apply --check "$root/desktop/gaoding-mac.patch"
git apply "$root/desktop/gaoding-mac.patch"
cp -R "$root/apps/gaoding-camera" apps/
mkdir -p apps/koubo-android
cp -R "$root/apps/koubo-android/assets" apps/koubo-android/
cp "$root/scripts/bundle-gaoding-local.sh" scripts/
printf '已准备好完整桌面源码，目录为 %s\n' "$PWD"
