#!/bin/bash
set -eu
if [[ "$*" != *"pomace/pomace.xcodeproj"* ]] ; then exec /usr/bin/xcodebuild "$@"; fi
targets=()
while [[ $# -gt 0 ]]; do
 case "$1" in
  -configuration) cfg="$2";shift;;
  -target) targets+=("$2");shift;;
  SYMROOT=*) out="${1#SYMROOT=}";;
  -arch) arch="$2";shift;;
 esac
 shift
done
dir="$out/$cfg"
mkdir -p "$dir"
for t in "${targets[@]}"; do
    /usr/bin/clang -c -fobjc-arc -fmodules -arch "$arch" -mmacosx-version-min=13.3 -O2 -fblocks -Wno-deprecated-declarations -o "$dir/$t.o" "pomace/$t/$t.m"
    /usr/bin/libtool -static -o "$dir/lib$t.a" "$dir/$t.o"
done
