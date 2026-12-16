# 从源码构建稿定

从 GitHub 下载源码并解压，或用 Git 克隆本仓库。在项目根目录打开终端。首次构建需要联网下载依赖，签名私钥没有放进 Git。

## iPhone

[主屏幕版与自行部署](iphone/README.md) · [原生 Xcode 工程与测试](../apps/ios/README.md)。主屏幕版内含普通话识别模型，原生版使用系统语音识别。

## 安卓

使用 macOS 或 Linux，准备 JDK 21、Android SDK Platform 35、Build Tools 35.0.0，并让 `ANDROID_HOME` 指向 SDK 目录。构建还用到 Bash、curl、zip、unzip 和 shasum。

```bash
bash apps/koubo-android/build.sh
LAN_SOURCE=1 bash apps/koubo-android/build.sh
```

第一条生成离线版，第二条生成联网版。APK 在 `apps/koubo-android/build/`。两者包名相同。自己构建的包使用本机生成的调试签名，不能直接覆盖其他人签名的版本，切换前备份稿件。

构建脚本会依次检查字幕时间、纠错、跟读、音画对齐和 MJPEG。录制测试见 [安卓说明](../apps/koubo-android/README.md)。

## Mac 独立口播相机

需要 Apple 芯片 Mac、带 Swift 和 macOS SDK 的 Xcode 或 Command Line Tools。运行下面的脚本会在本机下载并校验 Vosk、千问和 llama.cpp 等依赖，生成本地签名的应用。使用支持 macOS 26 SDK 的工具链可编入 Apple 智能支持。

```bash
mkdir -p build
bash apps/gaoding-camera/build.sh "$PWD/build/稿定口播相机.app"
```

独立相机可以在「AI 写稿」中编辑正文，在「字幕与剪辑」中选择最近录像或导入本地视频。点击时间可以试听原片。剪辑导出为 MP4 和独立 SRT 字幕。

不用麦克风即可测试。输出文件需尚不存在，内置千问测试需要 macOS 14 及以上。

```bash
bin="$PWD/build/稿定口播相机.app/Contents/MacOS/PortraitStudio"
"$bin" --verify-draft
"$bin" --verify-edit "$PWD/examples/input.mp4" "$PWD/build/edited.mp4"
"$bin" --verify "$PWD/examples/input.mp4" "$PWD/build/effects.mp4"
```

## 完整桌面版

需要录屏和悬浮提词窗时，先准备 Git、Bun、Rust 和 Xcode，阅读 [上游构建指南](https://github.com/joeseesun/capwise/blob/v0.3.27/apps/desktop-gpui/README.md)。预留充足的构建空间。

```bash
bash scripts/prepare-desktop.sh
cd build/capwise
bun install
bun run cap-setup
bash scripts/prepare-gpui-dependency.sh
cd apps/desktop-gpui
CARGO_PROFILE_DEV_DEBUG=0 CARGO_INCREMENTAL=0 cargo build --bin cap-gpui --locked -j 4
cd ../..
bash scripts/bundle-gaoding-local.sh
```

准备脚本下载 [Capwise v0.3.27](https://github.com/joeseesun/capwise/tree/7bece0e47171ab65cfdd64f63562cc651c9b5e1c)，核对提交后应用 [稿定补丁](../desktop/gaoding-mac.patch) 并复制口播相机及所需资源。如果 `build/capwise` 已存在，脚本会停止，避免覆盖文件。后续编译可直接进入已准备好的源码目录。

完整应用在 `build/capwise/apps/desktop-gpui/target/稿定.app`。选择「文件 → 口播相机…」，将写好的口播稿复制到主程序的提词器编辑页，按 V 切换跟读，按 T 调整透明度。口播相机为 0.4，主录屏程序「关于」仍会显示 0.3。

`desktop/zed-rust-1.92.patch` 和 `desktop/cidre-clang-build.sh` 是旧工具链的兼容文件。正常构建不自动应用它们。前者用于 Rust 1.92 下的 zed-cap 源码，后者仅用于缺少完整 Xcode 时用 clang 编译 cidre 的 pomace 工程。不要替换系统工具。
